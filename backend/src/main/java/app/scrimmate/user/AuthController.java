package app.scrimmate.user;

import app.scrimmate.common.ApiException;
import app.scrimmate.security.AppUserPrincipal;
import app.scrimmate.user.AuthDtos.*;
import app.scrimmate.waiver.WaiverController;
import app.scrimmate.waiver.WaiverService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Auth", description = "Registration, login, token refresh")
public class AuthController {

    private final AuthService authService;
    private final UserRepository userRepo;
    private final WaiverService waiverService;

    public AuthController(AuthService authService,
                          UserRepository userRepo,
                          WaiverService waiverService) {
        this.authService = authService;
        this.userRepo = userRepo;
        this.waiverService = waiverService;
    }

    @PostMapping("/register")
    @Operation(summary = "Create an account (requires accepting the current waiver)")
    public ResponseEntity<TokenResponse> register(@Valid @RequestBody RegisterRequest request,
                                                   HttpServletRequest httpRequest) {
        TokenResponse response = authService.register(request, WaiverController.clientIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/login")
    @Operation(summary = "Sign in and receive an access + refresh token pair")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @GetMapping("/config")
    @Operation(summary = "What sign-in methods this server offers",
               description = "Lets the login page decide whether to draw the Google button "
                           + "rather than hardcoding it and showing a button that can't work.")
    public AuthConfigResponse config() {
        return authService.authConfig();
    }

    @PostMapping("/google")
    @Operation(summary = "Sign in with a Google ID token",
               description = "Links to an existing account by Google's immutable 'sub' claim, "
                           + "falling back to the Google-verified email address. A brand-new "
                           + "account must still accept the waiver explicitly.")
    public TokenResponse google(@Valid @RequestBody GoogleSignInRequest request,
                                 HttpServletRequest httpRequest) {
        return authService.signInWithGoogle(request, WaiverController.clientIp(httpRequest));
    }

    @GetMapping("/verify")
    @Operation(summary = "Confirm an email address using the token from the link")
    public VerificationStatusResponse verify(@RequestParam String token) {
        return authService.verifyEmail(token);
    }

    @PostMapping("/resend-verification")
    @Operation(summary = "Send a fresh confirmation link")
    public VerificationStatusResponse resendVerification(
            @AuthenticationPrincipal AppUserPrincipal principal) {
        return authService.resendVerification(principal.getUserId());
    }

    @PostMapping("/refresh")
    @Operation(summary = "Exchange a refresh token for a new token pair (rotating)")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return authService.refresh(request.refreshToken());
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke all refresh tokens for the current user")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal AppUserPrincipal principal) {
        authService.logout(principal.getUserId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    @Operation(summary = "Current user profile, including whether their waiver is up to date")
    public UserResponse me(@AuthenticationPrincipal AppUserPrincipal principal) {
        User user = userRepo.findById(principal.getUserId())
                .orElseThrow(() -> ApiException.notFound("User"));
        return UserResponse.from(user, waiverService.currentVersionNumber());
    }
}
