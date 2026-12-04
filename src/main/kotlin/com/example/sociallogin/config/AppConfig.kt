package com.example.sociallogin.config

import org.apache.kafka.clients.admin.NewTopic
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.kafka.config.TopicBuilder
import org.springframework.web.client.RestClient
import java.time.Clock
import java.time.Duration

@Configuration
class AppConfig {

    /** 테스트에서 시계를 바꿔 30일·60일을 기다리지 않고 확인하기 위해 현재 시각은 Clock으로 받는다 (TRD 13장). */
    @Bean
    fun clock(): Clock = Clock.systemUTC()

    /** Google·Apple·LINE 서버 호출용. 오래 기다리지 않도록 시간 제한을 둔다. */
    @Bean
    fun restClient(builder: RestClient.Builder): RestClient {
        val factory = SimpleClientHttpRequestFactory().apply {
            setConnectTimeout(Duration.ofSeconds(3))
            setReadTimeout(Duration.ofSeconds(5))
        }
        return builder.requestFactory(factory).build()
    }

    @Bean
    fun loginHistoryTopic(props: AppProperties): NewTopic =
        TopicBuilder.name(props.kafka.loginHistoryTopic).partitions(3).replicas(1).build()

    @Bean
    fun appleRevokeTopic(props: AppProperties): NewTopic =
        TopicBuilder.name(props.kafka.appleRevokeTopic).partitions(1).replicas(1).build()
}
