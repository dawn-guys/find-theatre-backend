package com.dawnguys.findtheatre.user;

import com.dawnguys.findtheatre.user.dto.ChangePasswordRequest;
import com.dawnguys.findtheatre.user.dto.DeleteUserRequest;
import com.dawnguys.findtheatre.user.dto.PasswordResetRequest;
import com.dawnguys.findtheatre.user.dto.SignupRequest;
import com.dawnguys.findtheatre.user.dto.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "User", description = "회원 CRUD API")
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

        private final UserService userService;

        @Operation(summary = "회원가입")
        @PostMapping("/signup")
        public ResponseEntity<UserResponse> signup(@Valid @RequestBody SignupRequest request) {
                return ResponseEntity.status(HttpStatus.CREATED).body(userService.signup(request));
        }

        @Operation(summary = "회원 단건 조회")
        @GetMapping("/{id}")
        public ResponseEntity<UserResponse> getUser(@PathVariable Long id) {
                return ResponseEntity.ok(userService.getUser(id));
        }

        @Operation(summary = "비밀번호 변경")
        @PatchMapping("/{id}/password")
        public ResponseEntity<UserResponse> changePassword(
                        @PathVariable Long id,
                        @Valid @RequestBody ChangePasswordRequest request) {
                return ResponseEntity.ok(userService.changePassword(id, request));
        }

        @Operation(summary = "비밀번호 찾기 (재설정)")
        @PostMapping("/password/reset")
        public ResponseEntity<Void> resetPassword(@Valid @RequestBody PasswordResetRequest request) {
                userService.resetPassword(request);
                return ResponseEntity.noContent().build();
        }

        @Operation(summary = "회원 탈퇴")
        @DeleteMapping("/{id}")
        public ResponseEntity<Void> deleteUser(
                        @PathVariable Long id,
                        @Valid @RequestBody DeleteUserRequest request) {
                userService.deleteUser(id, request);
                return ResponseEntity.noContent().build();
        }
}