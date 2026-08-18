package app.scrimmate.ground;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GroundSportRepository extends JpaRepository<GroundSport, Long> {

    List<GroundSport> findByGroundId(Long groundId);

    List<GroundSport> findByGroundIdIn(List<Long> groundIds);

    List<GroundSport> findByGroundIdAndStatus(Long groundId, GroundSport.Status status);

    Optional<GroundSport> findByGroundIdAndSportId(Long groundId, Long sportId);

    boolean existsByGroundIdAndSportIdAndStatus(Long groundId, Long sportId,
                                                GroundSport.Status status);

    List<GroundSport> findByStatus(GroundSport.Status status);
}
