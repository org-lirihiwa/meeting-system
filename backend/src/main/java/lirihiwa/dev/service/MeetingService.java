package lirihiwa.dev.service;

import lirihiwa.dev.config.RabbitConfig;
import lirihiwa.dev.event.MeetingAudioUploadedEvent;
import lirihiwa.dev.meeting.Meeting;
import lirihiwa.dev.meeting.MeetingRepository;
import lirihiwa.dev.meeting.MeetingStatus;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MeetingService {

    private final MeetingRepository meetingRepository;
    private final FileStorageService fileStorageService;
    private final RabbitTemplate rabbitTemplate;

    public MeetingService(MeetingRepository meetingRepository,
                          FileStorageService fileStorageService,
                          RabbitTemplate rabbitTemplate) {
        this.meetingRepository = meetingRepository;
        this.fileStorageService = fileStorageService;
        this.rabbitTemplate = rabbitTemplate;
    }

    @Transactional
    public Meeting uploadAudio(Long meetingId, MultipartFile file) {
        if (file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Audio file is empty");
        }
        Meeting meeting = findMeeting(meetingId);
        if (meeting.getStatus() == MeetingStatus.PROCESSING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Meeting is being processed");
        }

        String objectKey = fileStorageService.upload("meetings/" + meetingId, file);
        meeting.setAudioUrl(objectKey);
        meeting.setStatus(MeetingStatus.CREATED);

        publishAfterCommit(new MeetingAudioUploadedEvent(meetingId, objectKey));
        return meeting;
    }

    @Transactional
    public Meeting retry(Long meetingId) {
        Meeting meeting = findMeeting(meetingId);
        if (meeting.getStatus() != MeetingStatus.FAILED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only FAILED meetings can be retried");
        }
        if (meeting.getAudioUrl() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Meeting has no audio");
        }
        meeting.setStatus(MeetingStatus.CREATED);

        publishAfterCommit(new MeetingAudioUploadedEvent(meetingId, meeting.getAudioUrl()));
        return meeting;
    }

    private Meeting findMeeting(Long meetingId) {
        return meetingRepository.findById(meetingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Meeting not found"));
    }

    private void publishAfterCommit(MeetingAudioUploadedEvent event) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                rabbitTemplate.convertAndSend(RabbitConfig.AUDIO_UPLOADED_QUEUE, event);
            }
        });
    }
}