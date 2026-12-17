package com.watchparty.core.service;

import com.watchparty.contracts.enums.SubscriptionStatus;

public interface SubscriptionService {

    void setSubscription(String userId, SubscriptionStatus status);

    SubscriptionStatus checkSubscription(String userId);
}
