package ch.dboeckli.spring.restmvc.config;

import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.support.NoOpCacheManager;

import static org.assertj.core.api.Assertions.assertThat;

class CacheConfigurationTest {

    private final CacheConfiguration cacheConfiguration = new CacheConfiguration();

    @Test
    void returnsConcurrentMapCacheManagerWhenCachingEnabled() {
        assertThat(cacheConfiguration.cacheManager(true)).isInstanceOf(ConcurrentMapCacheManager.class);
    }

    @Test
    void returnsNoOpCacheManagerWhenCachingDisabled() {
        assertThat(cacheConfiguration.cacheManager(false)).isInstanceOf(NoOpCacheManager.class);
    }

}
