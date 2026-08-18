package app.scrimmate.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Nothing moves an event from OPEN to COMPLETED on its own.
 *
 * <p>This is the piece that is easy to forget and painful to retrofit: without
 * it, finished games sit in the feed forever, and status logic starts leaking
 * into request handlers ("if the event is in the past, pretend it's completed")
 * where it gets duplicated and drifts out of sync.
 *
 * <p>Runs every 15 minutes. Safe to run concurrently on multiple instances —
 * each update is idempotent and re-filters on the current status.
 */
@Component
public class EventLifecycleJob {

    private static final Logger log = LoggerFactory.getLogger(EventLifecycleJob.class);

    private final EventRepository eventRepo;
    private final EventParticipantRepository participantRepo;

    public EventLifecycleJob(EventRepository eventRepo,
                             EventParticipantRepository participantRepo) {
        this.eventRepo = eventRepo;
        this.participantRepo = participantRepo;
    }

    @Scheduled(fixedDelayString = "PT15M", initialDelayString = "PT1M")
    @Transactional
    public void run() {
        completeFinishedEvents();
        cancelUnderSubscribedEvents();
    }

    /** Anything whose end time has passed is done. */
    private void completeFinishedEvents() {
        List<Event> finished = eventRepo.findFinishedButNotCompleted(Instant.now());
        for (Event event : finished) {
            event.setStatus(Event.Status.COMPLETED);
            eventRepo.save(event);
        }
        if (!finished.isEmpty()) {
            log.info("Marked {} event(s) COMPLETED", finished.size());
        }
    }

    /**
     * A game that never reached its minimum player count by kick-off is
     * cancelled rather than left hanging, so the people who did sign up get a
     * clear signal instead of turning up to a 3-a-side that needed 10.
     */
    private void cancelUnderSubscribedEvents() {
        List<Event> started = eventRepo.findStartedButNotResolved(Instant.now());
        int cancelled = 0;

        for (Event event : started) {
            int joined = participantRepo.countJoined(event.getId());
            if (joined < event.getMinPlayers()) {
                event.setStatus(Event.Status.CANCELLED);
                event.setCancelledReason(
                        "Automatically cancelled — only " + joined + " of the "
                      + event.getMinPlayers() + " players needed had signed up.");
                eventRepo.save(event);
                cancelled++;
            }
        }
        if (cancelled > 0) {
            log.info("Auto-cancelled {} under-subscribed event(s)", cancelled);
        }
    }
}
