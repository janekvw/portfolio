package nl.janek.portfolio.guestbook;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/** Only a process that serves visitors subscribes; the worker only publishes. */
@Configuration
@ConditionalOnWebApplication
class GuestbookLiveConfiguration {
  @Bean
  RedisMessageListenerContainer guestbookListener(
      RedisConnectionFactory connections, GuestbookLiveUpdates updates) {
    var container = new RedisMessageListenerContainer();
    container.setConnectionFactory(connections);
    container.addMessageListener(updates, ChannelTopic.of(GuestbookLiveUpdates.CHANNEL));
    return container;
  }
}
