package ru.certify.notify;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class SmsGateway {

    private static final Logger log = LoggerFactory.getLogger(SmsGateway.class);

    private final MailService mailService;

    public SmsGateway(MailService mailService) {
        this.mailService = mailService;
    }

    public void send(String phone, String text) {
        log.info("SMS to {}: {}", phone, text);
        String mailbox = "sms" + phone.replace("+", "") + "@sms.certify.local";
        mailService.send(mailbox, "SMS для " + phone, text);
    }
}
