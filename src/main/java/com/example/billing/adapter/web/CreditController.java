package com.example.billing.adapter.web;

import com.example.billing.adapter.web.CreditApiViews.CreditLedgerView;
import com.example.billing.adapter.web.CreditApiViews.GrantCreditRequest;
import com.example.billing.application.CreditService;
import com.example.billing.application.GrantCreditCommand;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * HTTP endpoints for manual credit grants and account credit ledger queries.
 */
@RestController
@RequestMapping("/api/accounts/{accountId}/credits")
public class CreditController {

    private final CreditService credits;

    public CreditController(CreditService credits) {
        this.credits = credits;
    }

    @PostMapping
    public ResponseEntity<CreditLedgerView> grant(
            @PathVariable("accountId") String accountId,
            @RequestBody GrantCreditRequest req
    ) {
        GrantCreditCommand cmd = new GrantCreditCommand(accountId, req.idempotencyKey(), req.amount(), req.reason());
        return CreditViewMapper.toGrantResponse(credits.grant(cmd));
    }

    @GetMapping
    public List<CreditLedgerView> list(@PathVariable("accountId") String accountId) {
        return CreditViewMapper.toHistoryList(credits.listByAccount(accountId));
    }
}
