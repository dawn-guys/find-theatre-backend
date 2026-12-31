package com.dawnguys.findtheatre.auth.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

class EmailServiceTest {

    @Test
    void 메일_서버_오류로_발송하지_못하면_이메일_발송_실패로_응답한다() {
        // given: JavaMailSender는 접속·인증·전송 오류를 MailException(런타임 예외)으로 던진다.
        JavaMailSender mailSender = mock(JavaMailSender.class);
        given(mailSender.createMimeMessage()).willReturn(new MimeMessage((Session) null));
        willThrow(new MailSendException("메일 서버 접속 실패")).given(mailSender).send(any(MimeMessage.class));

        // when & then
        assertThatThrownBy(() -> new EmailService(mailSender).sendVerificationCode("user@example.com", "123456"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.EMAIL_SEND_FAILED));
    }

    @Test
    void 메일_서버가_응답하지_않아도_끝없이_기다리지_않도록_시간_제한을_둔다() {
        // 설정하지 않으면 Jakarta Mail은 접속·읽기·쓰기를 제한 없이 기다린다.
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration.class))
                .run(context -> {
                    Properties properties = context.getBean(JavaMailSenderImpl.class).getJavaMailProperties();
                    for (String name : new String[] { "connectiontimeout", "timeout", "writetimeout" }) {
                        assertThat(properties.getProperty("mail.smtp." + name)).as(name).isNotNull()
                                .satisfies(value -> assertThat(Integer.parseInt(value)).isBetween(1, 10_000));
                    }
                });
    }

    @Test
    void 메일을_수락한_서버가_연결_종료에_응답하지_않아도_발송은_성공한다() throws Exception {
        // given: 메일은 수락(250)하지만 QUIT에는 응답하지 않는 서버. 여기서 실패로 처리하면 사용자는 메일을 받고도 인증코드를 쓸 수 없다.
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            CompletableFuture<Boolean> accepted = CompletableFuture.supplyAsync(() -> acceptMailWithoutQuitReply(server));

            new ApplicationContextRunner()
                    .withInitializer(new ConfigDataApplicationContextInitializer())
                    .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration.class))
                    .withPropertyValues(
                            "spring.mail.host=" + server.getInetAddress().getHostAddress(),
                            "spring.mail.port=" + server.getLocalPort(),
                            "spring.mail.username=sender@example.com",
                            "spring.mail.password=test",
                            // 설정값(10초)을 다 기다리지 않도록 테스트에서만 줄인다.
                            "spring.mail.properties.mail.smtp.timeout=2000")
                    .run(context -> {
                        EmailService emailService = new EmailService(context.getBean(JavaMailSender.class));

                        // when & then
                        assertThatCode(() -> emailService.sendVerificationCode("user@example.com", "123456"))
                                .doesNotThrowAnyException();
                    });

            assertThat(accepted.get(10, TimeUnit.SECONDS)).as("서버가 메일을 수락함").isTrue();
        }
    }

    /** 메일 한 통을 받고, QUIT 뒤에는 응답 없이 상대가 연결을 끊을 때까지 기다린다. 메일을 수락했으면 true. */
    private static boolean acceptMailWithoutQuitReply(ServerSocket server) {
        boolean accepted = false;
        try (Socket socket = server.accept()) {
            BufferedReader in = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            OutputStream out = socket.getOutputStream();
            reply(out, "220 test");
            String line;
            while ((line = in.readLine()) != null) {
                if (line.startsWith("EHLO")) {
                    reply(out, "250-test\r\n250 AUTH PLAIN");
                } else if (line.startsWith("AUTH")) {
                    reply(out, "235 ok");
                } else if (line.equals("DATA")) {
                    reply(out, "354 go");
                    while (!".".equals(in.readLine())) {
                        // 본문 끝(.)까지 읽는다.
                    }
                    reply(out, "250 accepted");
                    accepted = true;
                } else if (!line.equals("QUIT")) {
                    reply(out, "250 ok");
                }
            }
        } catch (IOException e) {
            // 상대가 연결을 바로 끊으면 읽는 중에 오류가 날 수 있다. 메일을 수락했는지만 돌려준다.
        }
        return accepted;
    }

    private static void reply(OutputStream out, String message) throws IOException {
        out.write((message + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }
}
