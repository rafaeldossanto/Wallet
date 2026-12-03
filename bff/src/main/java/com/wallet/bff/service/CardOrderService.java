package com.wallet.bff.service;

import com.wallet.bff.cache.ScreenCache;
import com.wallet.bff.client.CoreApi;
import com.wallet.bff.model.dto.request.CardOrderRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** The order of the credit cards, kept by the core. */
@Service
@RequiredArgsConstructor
public class CardOrderService {

    private final CoreApi coreApi;
    private final ScreenCache cache;

    /** The cached cards list and home hold the old order: the next look must come from the core. */
    public void save(UUID userId, CardOrderRequest request) {
        coreApi.saveCardOrder(request);
        cache.evictUser(userId);
    }
}
