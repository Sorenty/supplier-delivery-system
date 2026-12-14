package org.example.delivery;
import org.springframework.amqp.core.*;
import org.springframework.context.annotation.*;
@Configuration
public class BrokerConfig {
  public static final String ORDERS="order.created", STATUS="delivery.status";
  @Bean Queue orderCreated(){return QueueBuilder.durable(ORDERS).deadLetterExchange("").deadLetterRoutingKey(ORDERS+".dead").build();}
  @Bean Queue deliveryStatus(){return QueueBuilder.durable(STATUS).deadLetterExchange("").deadLetterRoutingKey(STATUS+".dead").build();}
  @Bean Queue orderDead(){return QueueBuilder.durable(ORDERS+".dead").build();}
  @Bean Queue statusDead(){return QueueBuilder.durable(STATUS+".dead").build();}
}