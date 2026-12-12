package nl.janek.portfolio.canvas;

import java.util.List;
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
    container.addMessageListener(
        live,
        List.of(ChannelTopic.of(CanvasLive.CHANNEL), ChannelTopic.of(CanvasLive.REDRAW_CHANNEL)));
    return container;
  }
}
