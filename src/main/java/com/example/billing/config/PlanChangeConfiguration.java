package com.example.billing.config;

import com.example.billing.adapter.persistence.JdbcCreditLedgerRepository;
import com.example.billing.adapter.persistence.JdbcPlanChangeRepository;
import com.example.billing.application.AccountService;
import com.example.billing.application.CreditLedgerRepository;
import com.example.billing.application.CreditService;
import com.example.billing.application.InvoiceRepository;
import com.example.billing.application.InvoiceService;
import com.example.billing.application.PlanChangeEvaluator;
import com.example.billing.application.PlanChangeRepository;
import com.example.billing.application.PlanChangeService;
import com.example.billing.application.PlanChangeSettlement;
import com.example.billing.application.PlanRepository;
import com.example.billing.application.PlanService;
import com.example.billing.application.ServiceRuntime;
import com.example.billing.application.SubscriptionRepository;
import com.example.billing.application.UsageService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Wires credit and plan-change repositories, invoice settlement, and mid-cycle plan change services.
 */
@Configuration
public class PlanChangeConfiguration {

    private final SubscriptionRepository subscriptions;
    private final InvoiceRepository invoices;
    private final PlanRepository plans;
    private final ServiceRuntime runtime;

    public PlanChangeConfiguration(
            SubscriptionRepository subscriptions,
            InvoiceRepository invoices,
            PlanRepository plans,
            ServiceRuntime runtime
    ) {
        this.subscriptions = subscriptions;
        this.invoices = invoices;
        this.plans = plans;
        this.runtime = runtime;
    }

    @Bean
    public CreditLedgerRepository creditLedgerRepository(JdbcClient jdbc) {
        return new JdbcCreditLedgerRepository(jdbc);
    }

    @Bean
    public PlanChangeRepository planChangeRepository(JdbcClient jdbc) {
        return new JdbcPlanChangeRepository(jdbc);
    }

    @Bean
    public InvoiceService invoiceService(
            AccountService accountService,
            PlanService planService,
            UsageService usageService,
            CreditService creditService
    ) {
        return new InvoiceService(
                invoices, subscriptions, accountService, planService, usageService, creditService, runtime);
    }

    @Bean
    public PlanChangeEvaluator planChangeEvaluator(UsageService usageService) {
        return new PlanChangeEvaluator(plans, invoices, usageService, runtime.clock());
    }

    @Bean
    public PlanChangeSettlement planChangeSettlement(CreditService creditService) {
        return new PlanChangeSettlement(invoices, creditService, runtime);
    }

    @Bean
    public PlanChangeService planChangeService(
            AccountService accountService,
            PlanChangeRepository planChanges,
            PlanChangeEvaluator evaluator,
            PlanChangeSettlement settlement
    ) {
        return new PlanChangeService(subscriptions, accountService, planChanges, evaluator, settlement);
    }
}
