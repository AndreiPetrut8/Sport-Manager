package com.teammanager.realtime.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.teammanager.contracts.domain.PlayerStatus;
import com.teammanager.contracts.domain.ProposalStatus;
import com.teammanager.contracts.domain.SportCode;
import com.teammanager.contracts.domain.TacticVisibility;
import com.teammanager.contracts.events.MatchScheduledEvent;
import com.teammanager.contracts.events.RosterUpdatedEvent;
import com.teammanager.contracts.events.TacticProposedEvent;
import com.teammanager.contracts.events.TacticPublishedEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;

class RabbitMessagingConfigTest {

    @Test
    void deserializesAllDomainEventsPublishedByCoreService() {
        MessageConverter producerConverter = new JacksonJsonMessageConverter();
        MessageConverter consumerConverter = new RabbitMessagingConfig().jacksonMessageConverter();

        Instant now = Instant.now();
        List<Object> events = List.of(
                new RosterUpdatedEvent(
                        UUID.randomUUID(), 1L, "FC Test", 7L, PlayerStatus.AVAILABLE, "PLAYER_ADDED", now),
                new MatchScheduledEvent(
                        UUID.randomUUID(), 2L, 1L, SportCode.FOOTBALL, "CS Rapid", now.plusSeconds(3600), now),
                new TacticProposedEvent(
                        UUID.randomUUID(), 3L, 2L, 1L, "4-3-3", ProposalStatus.PENDING, "tactical-agent", now),
                new TacticPublishedEvent(
                        UUID.randomUUID(), 4L, 1L, "Presing sus", "4-2-3-1", TacticVisibility.TEAM, 10L, now)
        );

        for (Object original : events) {
            Message amqpMessage = producerConverter.toMessage(original, new MessageProperties());
            Object decoded = consumerConverter.fromMessage(amqpMessage);
            assertThat(decoded).isEqualTo(original);
        }
    }
}
