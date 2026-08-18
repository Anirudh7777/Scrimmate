package app.scrimmate.waiver;

import app.scrimmate.common.ApiException;
import app.scrimmate.user.User;
import app.scrimmate.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Waiver versioning.
 *
 * <p>Storing "user accepted the waiver" as a boolean is the common mistake: the
 * moment the text changes you have no idea who agreed to what. We record the
 * version number, so publishing a new waiver re-prompts everyone automatically
 * without a migration or a manual reset.
 */
@Service
public class WaiverService {

    private final WaiverVersionRepository waiverRepo;
    private final UserRepository userRepo;

    public WaiverService(WaiverVersionRepository waiverRepo, UserRepository userRepo) {
        this.waiverRepo = waiverRepo;
        this.userRepo = userRepo;
    }

    @Transactional(readOnly = true)
    public WaiverVersion currentWaiver() {
        return waiverRepo.findByCurrentTrue()
                .orElseThrow(() -> new IllegalStateException(
                        "No current waiver version — check that migration V5 ran"));
    }

    @Transactional(readOnly = true)
    public int currentVersionNumber() {
        return currentWaiver().getVersion();
    }

    /**
     * Records acceptance. We keep the timestamp and source IP because "did this
     * person agree, and when" is the entire evidentiary point of a waiver.
     */
    @Transactional
    public void accept(Long userId, int acceptedVersion, String ipAddress) {
        WaiverVersion current = currentWaiver();
        if (acceptedVersion != current.getVersion()) {
            throw ApiException.badRequest(
                    "Waiver version " + acceptedVersion + " is not the current version ("
                  + current.getVersion() + "). Please re-read and accept the latest terms.");
        }

        User user = userRepo.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User"));

        user.setWaiverVersionAccepted(current.getVersion());
        user.setWaiverAcceptedAt(Instant.now());
        user.setWaiverAcceptedIp(truncateIp(ipAddress));
        userRepo.save(user);
    }

    /** Throws if the user has not accepted the current waiver. */
    @Transactional(readOnly = true)
    public void requireCurrentWaiver(User user) {
        int required = currentVersionNumber();
        if (!user.hasAcceptedWaiver(required)) {
            throw ApiException.waiverRequired(required);
        }
    }

    private String truncateIp(String ip) {
        if (ip == null) {
            return null;
        }
        return ip.length() > 64 ? ip.substring(0, 64) : ip;
    }
}
