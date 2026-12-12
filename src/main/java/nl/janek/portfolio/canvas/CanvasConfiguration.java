package nl.janek.portfolio.canvas;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/** Only a process that serves visitors listens for pixels. */
@Configuration
@ConditionalOnWebApplication
class CanvasConfiguration {
  @Bean
  RedisMessageListenerContainer canvasListener(
      RedisConnectionFactory connections, CanvasLive live) {
    var container = new RedisMessageListenerContainer();
    container.setConnectionFactory(connections);
    container.addMessageListener(live, ChannelTopic.of(CanvasLive.CHANNEL));
    return container;
  }
}
