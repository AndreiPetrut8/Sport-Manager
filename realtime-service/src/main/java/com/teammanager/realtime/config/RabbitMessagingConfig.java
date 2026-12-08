package com.teammanager.realtime.config;

import com.teammanager.contracts.messaging.MessagingTopology;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Declares the RabbitMQ exchange, durable queue, and routing-key bindings consumed by realtime-service,
 * aligned with {@link MessagingTopology} and core-service's Jackson 3 JSON message format.
 */
@Configuration
public class RabbitMessagingConfig {

    @Bean
    public TopicExchange domainEventsExchange() {
        return new TopicExchange(MessagingTopology.EVENTS_EXCHANGE, true, false);
    }

    @Bean
    public Queue realtimeEventsQueue() {
        return QueueBuilder.durable(MessagingTopology.QUEUE_REALTIME_EVENTS).build();
    }

    @Bean
    public Binding rosterUpdatedBinding(Queue realtimeEventsQueue, TopicExchange domainEventsExchange) {
        return BindingBuilder.bind(realtimeEventsQueue)
                .to(domainEventsExchange)
                .with(MessagingTopology.ROUTING_ROSTER_UPDATED);
    }

    @Bean
    public Binding matchScheduledBinding(Queue realtimeEventsQueue, TopicExchange domainEventsExchange) {
        return BindingBuilder.bind(realtimeEventsQueue)
                .to(domainEventsExchange)
                .with(MessagingTopology.ROUTING_MATCH_SCHEDULED);
    }

    @Bean
    public Binding tacticProposedBinding(Queue realtimeEventsQueue, TopicExchange domainEventsExchange) {
        return BindingBuilder.bind(realtimeEventsQueue)
                .to(domainEventsExchange)
                .with(MessagingTopology.ROUTING_TACTIC_PROPOSED);
    }

    @Bean
    public Binding tacticPublishedBinding(Queue realtimeEventsQueue, TopicExchange domainEventsExchange) {
        return BindingBuilder.bind(realtimeEventsQueue)
                .to(domainEventsExchange)
                .with(MessagingTopology.ROUTING_TACTIC_PUBLISHED);
    }

    @Bean
    public MessageConverter jacksonMessageConverter() {
        JacksonJsonMessageConverter converter = new JacksonJsonMessageConverter();
        DefaultJacksonJavaTypeMapper typeMapper = new DefaultJacksonJavaTypeMapper();
        typeMapper.addTrustedPackages(
                "com.teammanager.contracts.events",
                "com.teammanager.contracts.domain"
        );
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }
}
