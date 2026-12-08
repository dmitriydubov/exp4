package com.example.billing.adapter.web;

import com.example.billing.adapter.web.PlanChangeApiViews.PlanChangeQuoteRequest;
import com.example.billing.adapter.web.PlanChangeApiViews.PlanChangeQuoteView;
import com.example.billing.adapter.web.PlanChangeApiViews.PlanChangeRequest;
import com.example.billing.adapter.web.PlanChangeApiViews.PlanChangeView;
import com.example.billing.application.ApplyPlanChangeCommand;
import com.example.billing.application.PlanChangeQuoteCommand;
import com.example.billing.application.PlanChangeResult;
import com.example.billing.application.PlanChangeService;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * HTTP endpoints for mid-cycle plan change quotes, execution, and history.
 */
@RestController
@RequestMapping("/api/subscriptions/{subscriptionId}")
public class PlanChangeController {

    private final PlanChangeService planChanges;

    public PlanChangeController(PlanChangeService planChanges) {
        this.planChanges = planChanges;
    }

    @PostMapping("/plan-change/quote")
    public PlanChangeQuoteView quote(
            @PathVariable("subscriptionId") String subscriptionId,
            @RequestBody PlanChangeQuoteRequest req
    ) {
        return PlanChangeViewMapper.toQuoteView(planChanges.quote(
                new PlanChangeQuoteCommand(subscriptionId, req.targetPlanCode(), req.targetSeats(), req.effectiveAt())));
    }

    @PostMapping("/plan-change")
    public ResponseEntity<PlanChangeView> apply(
            @PathVariable("subscriptionId") String subscriptionId,
            @RequestBody PlanChangeRequest req
    ) {
        PlanChangeResult result = planChanges.apply(new ApplyPlanChangeCommand(
                subscriptionId, req.idempotencyKey(), req.targetPlanCode(), req.targetSeats(), req.effectiveAt()));
        return IdempotentResponse.of(result.replayed(), PlanChangeViewMapper.toApplyView(result));
    }

    @GetMapping("/plan-changes")
    public List<PlanChangeView> list(@PathVariable("subscriptionId") String subscriptionId) {
        return IdempotentResponse.mapList(planChanges.listBySubscription(subscriptionId), PlanChangeViewMapper::toHistoryView);
    }
}
