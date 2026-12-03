package com.wallet.bff.service;

import com.wallet.bff.client.CoreApi;
import com.wallet.bff.model.dto.request.AnnualSubscriptionRequest;
import com.wallet.bff.model.dto.response.AnnualSubscriptionResponse;
import com.wallet.bff.model.dto.response.SubscriptionsResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * The subscriptions screen: what the core detects on the credit cards and what the user marked.
 * Not cached: the core computes it from data it already has, and every change here (hiding one,
 * marking one) must show on the next look. None of it changes the month's plan.
 */
@Service
@RequiredArgsConstructor
public class SubscriptionService {

    private final CoreApi coreApi;

    public SubscriptionsResponse subscriptions() {
        return coreApi.subscriptions();
    }

    public void hide(String id) {
        coreApi.hideSubscription(id);
    }

    public void unhide(String id) {
        coreApi.unhideSubscription(id);
    }

    public AnnualSubscriptionResponse markAnnual(AnnualSubscriptionRequest request) {
        return coreApi.markAnnualSubscription(request);
    }

    public void unmarkAnnual(String id) {
        coreApi.unmarkAnnualSubscription(id);
    }
}
