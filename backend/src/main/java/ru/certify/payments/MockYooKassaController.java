package ru.certify.payments;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriComponentsBuilder;
import ru.certify.common.ApiException;
import ru.certify.common.Money;

import java.net.URI;

@RestController
@RequestMapping("/mock-yookassa")
public class MockYooKassaController {

    private final MockYooKassa psp;

    public MockYooKassaController(MockYooKassa psp) {
        this.psp = psp;
    }

    private static final String STYLE = """
            <style>
            *{box-sizing:border-box}body{margin:0;font-family:-apple-system,Inter,Roboto,sans-serif;background:#f2f3f5;color:#141826}
            .top{background:#fff;padding:16px 20px;border-bottom:1px solid #e3e5ec;font-weight:700;font-size:17px}
            .top span{color:#6b7183;font-weight:400;font-size:13px;display:block}
            .box{max-width:440px;margin:20px auto;background:#fff;border-radius:16px;padding:20px;box-shadow:0 2px 10px rgba(20,24,38,.06)}
            .sum{font-size:28px;font-weight:800;margin:4px 0 4px}.muted{color:#6b7183;font-size:14px}
            button,.btn{display:block;width:100%;height:52px;border:0;border-radius:12px;font-size:16px;font-weight:600;margin-top:12px;cursor:pointer}
            .pay{background:#0b7a55;color:#fff}.sbp{background:#1d1d6b;color:#fff}.decl{background:#fdecec;color:#c2272d}
            input{width:100%;height:52px;border:1px solid #e3e5ec;border-radius:8px;padding:0 14px;font-size:16px;margin-top:6px}
            label{display:block;margin-top:14px;font-size:14px;color:#4a5163}.row{display:flex;gap:12px}.row>div{flex:1}
            .err{background:#fdecec;color:#c2272d;padding:12px;border-radius:8px;margin-top:12px;font-size:14px}
            .hint{background:#eeeefd;color:#3b3bd8;padding:12px;border-radius:8px;margin-top:16px;font-size:13px;line-height:1.5}
            </style>
            """;

    private ResponseEntity<String> html(String body) {
        String page = "<!doctype html><html lang=\"ru\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>ЮKassa (тестовый режим)</title>"
                + STYLE + "</head><body><div class=\"top\">ЮKassa<span>Тестовый платёжный шлюз Certify</span></div>" + body + "</body></html>";
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(page);
    }

    @GetMapping("/checkout/{id}")
    public ResponseEntity<String> checkout(@PathVariable String id) {
        MockYooKassa.PspObject payment = psp.load(id, "payment").orElse(null);
        if (payment == null) {
            return html("<div class=\"box\">Платёж не найден</div>");
        }
        String description = HtmlUtils.htmlEscape(String.valueOf(payment.data().get("description")));
        if (!"pending".equals(payment.status())) {
            return html("<div class=\"box\"><div class=\"muted\">" + description + "</div><p>Платёж уже обработан</p>"
                    + doneLink(id) + "</div>");
        }
        return html("""
                <div class="box">
                  <div class="muted">%s</div>
                  <div class="sum">%s</div>
                  <div class="muted">Деньги будут удержаны до подтверждения кода покупателем</div>
                  <form method="post" action="/mock-yookassa/checkout/%s/pay"><input type="hidden" name="method" value="bank_card">
                    <button class="pay" type="submit">Оплатить картой •••• 1111</button></form>
                  <form method="post" action="/mock-yookassa/checkout/%s/pay"><input type="hidden" name="method" value="sbp">
                    <button class="sbp" type="submit">Оплатить через СБП</button></form>
                  <form method="post" action="/mock-yookassa/checkout/%s/decline">
                    <button class="decl" type="submit">Банк отклонил оплату (тест)</button></form>
                </div>
                """.formatted(description, Money.rub(payment.amount()), id, id, id));
    }

    private String doneLink(String id) {
        String url = psp.returnUrl(id);
        if (url == null) {
            return "<p class=\"muted\">Можно вернуться в приложение Certify.</p>";
        }
        return "<a class=\"btn pay\" style=\"text-align:center;line-height:52px;text-decoration:none\" href=\""
                + HtmlUtils.htmlEscape(url) + "\">Вернуться в Certify</a>";
    }

    @PostMapping("/checkout/{id}/pay")
    public ResponseEntity<String> pay(@PathVariable String id, @RequestParam(defaultValue = "bank_card") String method) {
        psp.markPaid(id, method);
        return redirectOrDone(id, "success");
    }

    @PostMapping("/checkout/{id}/decline")
    public ResponseEntity<String> decline(@PathVariable String id) {
        psp.markDeclined(id);
        return redirectOrDone(id, "declined");
    }

    private ResponseEntity<String> redirectOrDone(String id, String result) {
        String url = psp.returnUrl(id);
        if (url != null) {
            URI target = UriComponentsBuilder.fromUriString(url).queryParam("result", result).queryParam("payment_id", id).build().toUri();
            return ResponseEntity.status(HttpStatus.SEE_OTHER).header(HttpHeaders.LOCATION, target.toString()).build();
        }
        String text = "success".equals(result) ? "Оплата прошла. Вернитесь в приложение Certify — код уже доступен."
                : "Банк отклонил оплату. Вернитесь в приложение и попробуйте ещё раз.";
        return html("<div class=\"box\"><p>" + text + "</p></div>");
    }

    @GetMapping("/card-widget")
    public ResponseEntity<String> cardWidget(@RequestParam(name = "return_url", required = false) String returnUrl) {
        return cardForm(returnUrl, null);
    }

    private ResponseEntity<String> cardForm(String returnUrl, String error) {
        String safeReturn = HtmlUtils.htmlEscape(returnUrl == null ? "" : returnUrl);
        String err = error == null ? "" : "<div class=\"err\">" + HtmlUtils.htmlEscape(error) + "</div>";
        return html("""
                <div class="box">
                  <div style="font-weight:700;font-size:18px">Карта для выплат</div>
                  <div class="muted">Данные карты передаются только в ЮKassa — Certify получит токен и последние 4 цифры</div>
                  %s
                  <form method="post" action="/mock-yookassa/card-widget">
                    <input type="hidden" name="return_url" value="%s">
                    <label>Номер карты<input name="number" inputmode="numeric" autocomplete="cc-number" placeholder="2200 0000 0000 4417" value="2200 1234 5602 4417"></label>
                    <div class="row"><div><label>ММ/ГГ<input name="expiry" placeholder="12/28" value="12/28"></label></div>
                    <div><label>CVC<input name="cvc" inputmode="numeric" placeholder="123" value="123"></label></div></div>
                    <button class="pay" type="submit">Привязать карту</button>
                  </form>
                  <div class="hint">Тестовые карты: любая карта с верной контрольной суммой (Luhn) привязывается;
                  4111 1111 1111 1111 — иностранная (отказ); 4000 0000 0000 0069 — заблокирована; 2200 0000 0000 0004 — выплаты на неё не проходят.</div>
                </div>
                """.formatted(err, safeReturn));
    }

    @PostMapping("/card-widget")
    public ResponseEntity<String> tokenize(@RequestParam(required = false) String number,
                                           @RequestParam(required = false) String expiry,
                                           @RequestParam(required = false) String cvc,
                                           @RequestParam(name = "return_url", required = false) String returnUrl) {
        String token;
        try {
            token = psp.tokenizeCard(number, expiry, cvc);
        } catch (ApiException e) {
            return cardForm(returnUrl, e.getMessage());
        }
        if (returnUrl != null && (returnUrl.startsWith("certify://") || returnUrl.startsWith("http://") || returnUrl.startsWith("https://"))) {
            URI target = UriComponentsBuilder.fromUriString(returnUrl).queryParam("token", token).build().toUri();
            return ResponseEntity.status(HttpStatus.SEE_OTHER).header(HttpHeaders.LOCATION, target.toString()).build();
        }
        return html("<div class=\"box\"><p>Карта привязана. Токен: <code>" + token + "</code></p></div>");
    }
}
