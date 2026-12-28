package com.dawnguys.findtheatre.auth.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.util.Properties;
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
}
