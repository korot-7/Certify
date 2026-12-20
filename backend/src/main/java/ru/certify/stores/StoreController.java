package ru.certify.stores;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.certify.listings.PriceHintService;
import ru.certify.security.CurrentUser;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/stores")
public class StoreController {

    private final StoreService stores;
    private final PriceHintService hints;

    public StoreController(StoreService stores, PriceHintService hints) {
        this.stores = stores;
        this.hints = hints;
    }

    @GetMapping
    public List<StoreViews.Store> list(@RequestParam(required = false) String q,
                                       @RequestParam(required = false) String category) {
        return stores.search(q, category, true).stream().map(StoreViews.Store::of).toList();
    }

    @GetMapping("/{id}/price-hint")
    public PriceHintService.PriceHint priceHint(@PathVariable UUID id) {
        CurrentUser.get();
        stores.get(id);
        return hints.hint(id);
    }
}
