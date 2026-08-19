package app.scrimmate.event;

import app.scrimmate.event.EventDtos.*;
import app.scrimmate.security.AppUserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/events")
@Tag(name = "Events", description = "Pickup games: browse, create, join, waitlist")
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    @GetMapping
    @Operation(summary = "Games near a point, filtered and sorted by distance",
               description = "The whole query runs in Postgres — PostGIS narrows by radius using "
                           + "the GiST index before any filtering, so this stays fast as the "
                           + "table grows.")
    public List<EventResponse> feed(
            @RequestParam double lat,
            @RequestParam double lng,
            @RequestParam(defaultValue = "25") double radiusKm,
            @RequestParam(required = false) Long sportId,
            @RequestParam(required = false) Long formatId,
            @RequestParam(required = false) String skill,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "false") boolean openOnly,
            @AuthenticationPrincipal AppUserPrincipal principal) {

        return eventService.feed(lat, lng, radiusKm, sportId, formatId, skill,
                from, to, openOnly, principal == null ? null : principal.getUserId());
    }

    @GetMapping("/mine")
    @Operation(summary = "Games you're hosting")
    public List<EventResponse> hosting(@AuthenticationPrincipal AppUserPrincipal principal) {
        return eventService.hostedBy(principal.getUserId());
    }

    @GetMapping("/joined")
    @Operation(summary = "Games you've joined or are waitlisted for")
    public List<EventResponse> joined(@AuthenticationPrincipal AppUserPrincipal principal) {
        return eventService.joinedBy(principal.getUserId());
    }

    @GetMapping("/{id}")
    @Operation(summary = "A single game, with its confirmed players")
    public EventResponse byId(@PathVariable Long id,
                               @RequestParam(required = false) Double lat,
                               @RequestParam(required = false) Double lng,
                               @AuthenticationPrincipal AppUserPrincipal principal) {
        return eventService.byId(id, principal == null ? null : principal.getUserId(), lat, lng);
    }

    @PostMapping
    @Operation(summary = "Host a new game")
    public ResponseEntity<EventResponse> create(
            @Valid @RequestBody CreateEventRequest request,
            @AuthenticationPrincipal AppUserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(eventService.create(request, principal.getUserId()));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Edit a game you host")
    public EventResponse update(@PathVariable Long id,
                                 @Valid @RequestBody UpdateEventRequest request,
                                 @AuthenticationPrincipal AppUserPrincipal principal) {
        return eventService.update(id, request, principal.getUserId());
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel a game you host")
    public EventResponse cancel(@PathVariable Long id,
                                 @RequestBody(required = false) CancelEventRequest request,
                                 @AuthenticationPrincipal AppUserPrincipal principal) {
        return eventService.cancel(id, request == null ? null : request.reason(),
                principal.getUserId());
    }

    @PostMapping("/{id}/join")
    @Operation(summary = "Join a game, or take a waitlist place if it's full",
               description = "Takes a pessimistic row lock on the event so simultaneous joins "
                           + "cannot overfill it. Returns JOINED or WAITLISTED.")
    public JoinResult join(@PathVariable Long id,
                            @AuthenticationPrincipal AppUserPrincipal principal) {
        return eventService.join(id, principal.getUserId());
    }

    @DeleteMapping("/{id}/leave")
    @Operation(summary = "Leave a game — promotes the next person off the waitlist")
    public EventResponse leave(@PathVariable Long id,
                                @AuthenticationPrincipal AppUserPrincipal principal) {
        return eventService.leave(id, principal.getUserId());
    }

    @GetMapping("/{id}/attendance")
    @Operation(summary = "The host's attendance sheet for a finished game")
    public List<AttendanceRow> attendanceSheet(@PathVariable Long id,
                                                @AuthenticationPrincipal AppUserPrincipal principal) {
        return eventService.attendanceSheet(id, principal.getUserId());
    }

    @PostMapping("/{id}/attendance")
    @Operation(summary = "Record who turned up",
               description = "Host only, and only after kick-off. Anyone left unmarked is "
                           + "excused rather than penalised — a forgetful host must not be "
                           + "able to damage someone's score by omission.")
    public EventResponse markAttendance(@PathVariable Long id,
                                         @Valid @RequestBody MarkAttendanceRequest request,
                                         @AuthenticationPrincipal AppUserPrincipal principal) {
        return eventService.markAttendance(id, request.entries(), principal.getUserId());
    }

    @PostMapping("/{id}/remove-participant")
    @Operation(summary = "Host removes a participant")
    public EventResponse removeParticipant(
            @PathVariable Long id,
            @Valid @RequestBody RemoveParticipantRequest request,
            @AuthenticationPrincipal AppUserPrincipal principal) {
        return eventService.removeParticipant(id, request.userId(),
                principal.getUserId(), request.reason());
    }
}
