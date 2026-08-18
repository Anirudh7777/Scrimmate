package app.scrimmate.waiver;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface WaiverVersionRepository extends JpaRepository<WaiverVersion, Long> {

    Optional<WaiverVersion> findByCurrentTrue();

    Optional<WaiverVersion> findByVersion(Integer version);
}
