package com.wallet.bff.controller;

import com.wallet.bff.model.dto.request.AnnualSubscriptionRequest;
import com.wallet.bff.model.dto.response.AnnualSubscriptionResponse;
import com.wallet.bff.model.dto.response.SubscriptionsResponse;
import com.wallet.bff.service.SubscriptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/subscriptions")
@RequiredArgsConstructor
public class SubscriptionController {

    private final SubscriptionService subscriptionService;

    /** The monthly subscriptions detected on the credit cards, the annual ones marked by hand, and their totals. */
    @GetMapping
    public SubscriptionsResponse subscriptions() {
        return subscriptionService.subscriptions();
    }

    /** "Not a subscription": the monthly one is not listed again. */
    @PostMapping("/hidden/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void hide(@PathVariable String id) {
        subscriptionService.hide(id);
    }

    /** Takes back {@link #hide}. */
    @DeleteMapping("/hidden/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unhide(@PathVariable String id) {
        subscriptionService.unhide(id);
    }

    /** Marks a card purchase from the statement as an annual plan. */
    @PostMapping("/annual")
    @ResponseStatus(HttpStatus.CREATED)
    public AnnualSubscriptionResponse markAnnual(@RequestBody AnnualSubscriptionRequest request) {
        return subscriptionService.markAnnual(request);
    }

    @DeleteMapping("/annual/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unmarkAnnual(@PathVariable String id) {
        subscriptionService.unmarkAnnual(id);
    }
}
