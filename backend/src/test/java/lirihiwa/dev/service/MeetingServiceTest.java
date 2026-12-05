package lirihiwa.dev.service;

import lirihiwa.dev.config.RabbitConfig;
import lirihiwa.dev.event.MeetingAudioUploadedEvent;
import lirihiwa.dev.meeting.Meeting;
import lirihiwa.dev.meeting.MeetingRepository;
import lirihiwa.dev.meeting.MeetingStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MeetingServiceTest {

    private final MeetingRepository meetings = mock(MeetingRepository.class);
    private final FileStorageService storage = mock(FileStorageService.class);
    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private final MeetingService service = new MeetingService(meetings, storage, rabbit);

    private final Meeting meeting = new Meeting("Планёрка", null, null);

    @BeforeEach
    void setUp() {
        when(meetings.findById(1L)).thenReturn(Optional.of(meeting));
        // Имитируем открытую транзакцию без базы данных.
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    void retrySendsEventOnlyAfterCommit() {
        meeting.setStatus(MeetingStatus.FAILED);
        meeting.setAudioUrl("meetings/1/audio.mp3");

        service.retry(1L);

        assertEquals(MeetingStatus.CREATED, meeting.getStatus());
        verifyNoInteractions(rabbit);

        TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);

        Object event = new MeetingAudioUploadedEvent(1L, "meetings/1/audio.mp3");
        verify(rabbit).convertAndSend(RabbitConfig.AUDIO_UPLOADED_QUEUE, event);
    }

    @Test
    void retryIsRejectedForCompletedMeeting() {
        meeting.setStatus(MeetingStatus.COMPLETED);
        meeting.setAudioUrl("meetings/1/audio.mp3");

        assertThrows(ResponseStatusException.class, () -> service.retry(1L));
    }

    @Test
    void uploadIsRejectedWhileProcessing() {
        meeting.setStatus(MeetingStatus.PROCESSING);
        var file = new MockMultipartFile("file", "audio.mp3", "audio/mpeg", new byte[]{1});

        assertThrows(ResponseStatusException.class, () -> service.uploadAudio(1L, file));
        verifyNoInteractions(storage);
    }
}
