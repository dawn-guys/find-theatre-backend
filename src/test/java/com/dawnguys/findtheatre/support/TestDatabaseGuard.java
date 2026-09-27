package com.dawnguys.findtheatre.support;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * test 프로필에서 접속할 DB 이름이 "_test"로 끝나지 않으면 빈을 만들기 전에(DataSource·Hibernate 초기화 전) 실패시킨다.
 *
 * <p>보조 장치다. 실제 보호는 개발 DB에 권한이 없는 테스트 전용 계정으로 접속하는 것이다.
 * src/test/resources/META-INF/spring.factories로 모든 스프링 부트 테스트에 등록된다.
 */
public class TestDatabaseGuard implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final String TEST_DB_SUFFIX = "_test";

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        ConfigurableEnvironment environment = context.getEnvironment();
        if (!environment.matchesProfiles("test")) {
            return;
        }

        String url = environment.getProperty("spring.datasource.url");
        String databaseName = databaseName(url);
        if (databaseName == null || !databaseName.endsWith(TEST_DB_SUFFIX)) {
            throw new IllegalStateException(
                    "테스트 DB 이름은 '" + TEST_DB_SUFFIX + "'로 끝나야 합니다. 개발 DB 보호를 위해 테스트를 중단합니다. url=" + url);
        }
    }

    /**
     * jdbc:postgresql://host:port/dbname?params 에서 dbname을 꺼낸다.
     */
    static String databaseName(String url) {
        if (url == null) {
            return null;
        }
        String withoutParams = url.split("\\?", 2)[0];
        int slash = withoutParams.lastIndexOf('/');
        if (slash < 0 || slash == withoutParams.length() - 1) {
            return null;
        }
        return withoutParams.substring(slash + 1);
    }
}
