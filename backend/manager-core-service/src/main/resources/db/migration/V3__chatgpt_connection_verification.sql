-- A ChatGPT connection is usable only after the account's model list was read successfully. NOT_ELIGIBLE: OpenAI
-- reported the account cannot use its plan in third-party apps. UNVERIFIED: signed in and plan usage granted, but
-- the model list could not be read yet (retried before the next AI request or from Settings).
ALTER TABLE chatgpt_connections DROP CONSTRAINT ck_chatgpt_connections_status;
ALTER TABLE chatgpt_connections ADD CONSTRAINT ck_chatgpt_connections_status CHECK (status IN (
    'NOT_CONNECTED', 'CONNECTED', 'REAUTH_REQUIRED', 'PLAN_USAGE_DISABLED', 'NOT_ELIGIBLE', 'UNVERIFIED'));
