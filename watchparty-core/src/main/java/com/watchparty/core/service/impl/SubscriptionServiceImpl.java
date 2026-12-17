package com.watchparty.core.service.impl;

import com.watchparty.core.service.SubscriptionService;

import com.watchparty.contracts.enums.SubscriptionStatus;
import com.watchparty.contracts.errors.SubscriptionRequiredException;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class SubscriptionServiceImpl implements SubscriptionService {

    // Binary subscription store: SUBSCRIBED vs UNSUBSCRIBED
    private final Map<String, SubscriptionStatus> userSubscriptions = new ConcurrentHashMap<>();

    @Override
    public void setSubscription(String userId, SubscriptionStatus status) {
        userSubscriptions.put(userId, status != null ? status : SubscriptionStatus.SUBSCRIBED);
    }

    @Override
    public SubscriptionStatus checkSubscription(String userId) {
        // Default to SUBSCRIBED if not explicitly marked UNSUBSCRIBED
        SubscriptionStatus status = userSubscriptions.getOrDefault(userId, SubscriptionStatus.SUBSCRIBED);
        if (status != SubscriptionStatus.SUBSCRIBED) {
            throw new SubscriptionRequiredException("Active subscription required to access Watch Party features");
        }
        return status;
    }
}
