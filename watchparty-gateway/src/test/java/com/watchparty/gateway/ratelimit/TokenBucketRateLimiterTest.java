package com.watchparty.gateway.ratelimit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TokenBucketRateLimiterTest {

    private TokenBucketRateLimiter defaultRateLimiter;
    private TokenBucketRateLimiter customRateLimiter;

    @BeforeEach
    void setUp() {
        defaultRateLimiter = new TokenBucketRateLimiter(); // 1 msg / 2 sec (capacity=1, refillRate=0.5)
        customRateLimiter = new TokenBucketRateLimiter(5, 5.0); // 5 tokens capacity, 5 tokens/sec
    }

    @Test
    @DisplayName("Should enforce 1 message per 2 seconds default limit")
    void testDefaultRateLimit_OneMessagePerTwoSeconds() throws Exception {
        String sessionId = "sess_default";

        // 1st message is permitted
        assertThat(defaultRateLimiter.tryConsume(sessionId)).isTrue();

        // 2nd immediate message is throttled
        assertThat(defaultRateLimiter.tryConsume(sessionId)).isFalse();
    }

    @Test
    @DisplayName("Should permit requests within token bucket capacity")
    void testRateLimit_WithinCapacity() {
        String sessionId = "sess_101";

        for (int i = 0; i < 5; i++) {
            assertThat(customRateLimiter.tryConsume(sessionId)).isTrue();
        }
    }

    @Test
    @DisplayName("Should throttle requests when bucket is exhausted")
    void testRateLimit_ExhaustedCapacity_Rejects() {
        String sessionId = "sess_102";

        for (int i = 0; i < 5; i++) {
            customRateLimiter.tryConsume(sessionId);
        }

        // 6th request should be rejected
        assertThat(customRateLimiter.tryConsume(sessionId)).isFalse();
    }

    @Test
    @DisplayName("Should replenish tokens after refill window")
    void testRateLimit_ReplenishesTokens() throws Exception {
        String sessionId = "sess_103";

        for (int i = 0; i < 5; i++) {
            customRateLimiter.tryConsume(sessionId);
        }
        assertThat(customRateLimiter.tryConsume(sessionId)).isFalse();

        // Wait 300ms for ~1.5 tokens to refill on 5 tokens/sec bucket
        Thread.sleep(300);
        assertThat(customRateLimiter.tryConsume(sessionId)).isTrue();
    }
}
