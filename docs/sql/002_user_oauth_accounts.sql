CREATE TABLE IF NOT EXISTS user_oauth_accounts (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider    VARCHAR(20) NOT NULL,
    provider_id VARCHAR(255) NOT NULL,
    created_at  TIMESTAMP NOT NULL DEFAULT now(),
    updated_at  TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT uk_user_oauth_accounts_provider UNIQUE (provider, provider_id)
);

CREATE INDEX IF NOT EXISTS idx_user_oauth_accounts_user_id ON user_oauth_accounts(user_id);

-- 기존에 LOCAL이 아닌 방식(GOOGLE/KAKAO)으로 이미 가입해 users 테이블에 provider/provider_id가
-- 남아있는 사용자들을, 새 연동 테이블에도 그대로 반영한다. 이걸 빼먹으면 기존 사용자가
-- 다음 로그인 때 "연동 필요" 화면을 보게 되는 심각한 회귀가 생긴다.
INSERT INTO user_oauth_accounts (user_id, provider, provider_id, created_at, updated_at)
SELECT id, provider, provider_id, now(), now()
FROM users
WHERE provider <> 'LOCAL' AND provider_id IS NOT NULL
ON CONFLICT (provider, provider_id) DO NOTHING;