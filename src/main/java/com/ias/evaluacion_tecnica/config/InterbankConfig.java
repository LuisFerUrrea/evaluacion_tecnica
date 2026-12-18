package com.ias.evaluacion_tecnica.config;

import com.ias.evaluacion_tecnica.client.HttpInterbankPaymentClient;
import com.ias.evaluacion_tecnica.client.InterbankPaymentStub;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import javax.net.ssl.SSLContext;
import java.time.Clock;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(InterbankProperties.class)
public class InterbankConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnProperty(name = "interbank.mode", havingValue = "stub", matchIfMissing = true)
    public InterbankPaymentStub interbankPaymentStub(InterbankProperties properties) {
        return new InterbankPaymentStub(properties.stub().behavior(), properties.stub().slowDelay(),
                properties.readTimeout());
    }

    @Bean
    @ConditionalOnProperty(name = "interbank.mode", havingValue = "http")
    public HttpInterbankPaymentClient httpInterbankPaymentClient(InterbankProperties properties,
                                                                 ObjectProvider<SslBundles> sslBundles) {
        return HttpInterbankPaymentClient.create(properties.baseUrl(), properties.apiKey(),
                properties.connectTimeout(), properties.readTimeout(), sslContext(properties, sslBundles));
    }

    private SSLContext sslContext(InterbankProperties properties, ObjectProvider<SslBundles> sslBundles) {
        String bundleName = properties.sslBundle();
        if (bundleName == null || bundleName.isBlank()) {
            return null;
        }
        SslBundles bundles = sslBundles.getIfAvailable();
        if (bundles == null) {
            throw new IllegalStateException("No hay SSL bundles configurados para mTLS");
        }
        return bundles.getBundle(bundleName).createSslContext();
    }
}
