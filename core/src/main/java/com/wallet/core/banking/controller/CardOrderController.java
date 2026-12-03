package com.wallet.core.banking.controller;

import com.wallet.core.banking.dto.CardOrderRequest;
import com.wallet.core.banking.service.CardOrderService;
import com.wallet.core.shared.security.CurrentUserId;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/internal/cards/order")
@RequiredArgsConstructor
public class CardOrderController {

    private final CardOrderService service;

    /** Saves the order of the credit cards; the next list of cards comes in it. */
    @PutMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@CurrentUserId UUID userId, @Valid @RequestBody CardOrderRequest request) {
        service.save(userId, request.accountIds());
    }
}
