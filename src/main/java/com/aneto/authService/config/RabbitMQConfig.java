package com.aneto.authService.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String EMAIL_QUEUE = "email.queue";
    public static final String EMAIL_EXCHANGE = "email.exchange";
    public static final String EMAIL_ROUTING_KEY = "email.send";

    public static final String BILLING_MODULE_ACCESS_QUEUE = "billing.module.access.queue";
    public static final String BILLING_EXCHANGE = "billing.exchange";
    public static final String BILLING_MODULE_ACCESS_ROUTING_KEY = "billing.module.access";

    @Bean("rabbitJsonConverter")
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    // 1. E-mail
    @Bean("emailQueue")
    public Queue emailQueue() {
        return new Queue(EMAIL_QUEUE, true);
    }

    @Bean("emailExchange")
    public Exchange emailExchange() {
        return new DirectExchange(EMAIL_EXCHANGE, true, false);
    }

    @Bean
    public Binding bindingEmail(
            @Qualifier("emailQueue") Queue emailQueue,
            @Qualifier("emailExchange") Exchange emailExchange) {
        return BindingBuilder
                .bind(emailQueue)
                .to(emailExchange)
                .with(EMAIL_ROUTING_KEY)
                .noargs();
    }

    // 2. Billing -> Acesso a Módulos
    @Bean("billingModuleAccessQueue")
    public Queue billingModuleAccessQueue() {
        return new Queue(BILLING_MODULE_ACCESS_QUEUE, true);
    }

    @Bean("billingExchange")
    public Exchange billingExchange() {
        return new DirectExchange(BILLING_EXCHANGE, true, false);
    }

    @Bean
    public Binding bindingBillingModuleAccess(
            @Qualifier("billingModuleAccessQueue") Queue billingModuleAccessQueue,
            @Qualifier("billingExchange") Exchange billingExchange) {
        return BindingBuilder
                .bind(billingModuleAccessQueue)
                .to(billingExchange)
                .with(BILLING_MODULE_ACCESS_ROUTING_KEY)
                .noargs();
    }
}