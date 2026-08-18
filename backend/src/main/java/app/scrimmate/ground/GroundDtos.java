package app.scrimmate.ground;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;

public final class GroundDtos {

    private GroundDtos() {}

    public record GroundSportEntry(
            @NotNull Long sportId,
            String sportName,
            @Min(1) @Max(50) Integer courtCount,
            @Size(max = 40) String surfaceType,
            Boolean indoor,
            @Size(max = 255) String notes
    ) {}

    public record GroundResponse(
            Long id,
            String name,
            String description,
            String addressLine,
            String city,
            String region,
            String country,
            double latitude,
            double longitude,
            Double distanceMetres,
            boolean hasLighting,
            boolean hasParking,
            boolean hasRestrooms,
            boolean hasWater,
            boolean isFree,
            String costNote,
            String openingHours,
            List<String> photoUrls,
            String status,
            Long submittedByUserId,
            String rejectionReason,
            List<GroundSportEntry> sports
    ) {}

    public record CreateGroundRequest(
            @NotBlank @Size(min = 3, max = 160)
            String name,

            @Size(max = 2000)
            String description,

            @Size(max = 255)
            String addressLine,

            @Size(max = 120) String city,
            @Size(max = 120) String region,
            @Size(max = 120) String country,
            @Size(max = 24) String postalCode,

            /*
             * Coordinates come from the map pin the user drags, which is more
             * reliable than geocoding a free-text address. If they're absent we
             * fall back to geocoding the address string.
             */
            @DecimalMin("-90.0") @DecimalMax("90.0")
            Double latitude,

            @DecimalMin("-180.0") @DecimalMax("180.0")
            Double longitude,

            Boolean hasLighting,
            Boolean hasParking,
            Boolean hasRestrooms,
            Boolean hasWater,
            Boolean isFree,

            @Size(max = 255) String costNote,
            @Size(max = 255) String openingHours,

            List<@Size(max = 500) String> photoUrls,

            @NotEmpty(message = "Pick at least one sport this ground supports")
            @Valid
            List<GroundSportEntry> sports,

            /*
             * Public venues only. An explicit acknowledgement rather than fine
             * print, because "no private residences" is a safety rule, not a
             * formality.
             */
            @AssertTrue(message = "Only public venues may be listed")
            Boolean confirmedPublicVenue
    ) {}

    public record SubmitGroundResult(
            GroundResponse ground,
            String message,
            List<NearbyGround> possibleDuplicates
    ) {}

    public record NearbyGround(Long id, String name, double distanceMetres) {}

    public record PendingGroundResponse(
            GroundResponse ground,
            String submittedByName,
            Instant submittedAt,
            List<NearbyGround> possibleDuplicates
    ) {}

    public record RejectGroundRequest(@NotBlank @Size(max = 500) String reason) {}
}
