package com.example.billing.application;

import com.example.billing.domain.CreditLedgerEntry;

public record CreditGrantResult(CreditLedgerEntry entry, boolean replayed) {
}
