package ru.certify.stores;

import java.time.LocalDate;

public interface StoreGateway {

    String adapter();

    StoreCheck check(String code, String pin, long declaredBalance, LocalDate declaredExpiry, String credentials);

    boolean ping(String credentials);
}
