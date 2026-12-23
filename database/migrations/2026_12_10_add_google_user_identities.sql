BEGIN;

CREATE TABLE IF NOT EXISTS turifa.user_identities (
	identity_id bigserial PRIMARY KEY,
	user_id bigint NOT NULL REFERENCES turifa.users(user_id) ON DELETE CASCADE,
	provider varchar(30) NOT NULL,
	provider_subject varchar(255) NOT NULL,
	created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
	CONSTRAINT user_identities_provider_check CHECK (provider IN ('GOOGLE')),
	CONSTRAINT user_identities_provider_subject_unique UNIQUE (provider, provider_subject),
	CONSTRAINT user_identities_user_provider_unique UNIQUE (user_id, provider)
);

COMMIT;
