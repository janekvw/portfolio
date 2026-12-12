package nl.janek.portfolio.howl;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/** Only a process that serves visitors listens for howls and limits them. */
@Configuration
@ConditionalOnWebApplication
class HowlConfiguration {
  @Bean
  HowlRateLimitFilter howlRateLimitFilter(StringRedisTemplate redis) {
    return new HowlRateLimitFilter(redis);
  }

  @Bean
  RedisMessageListenerContainer howlListener(RedisConnectionFactory connections, PackHowls howls) {
    var container = new RedisMessageListenerContainer();
    container.setConnectionFactory(connections);
    container.addMessageListener(howls, ChannelTopic.of(PackHowls.CHANNEL));
    return container;
  }
}
