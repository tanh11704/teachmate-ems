ALTER TABLE platform.media_assets
    DROP CONSTRAINT ck_media_purpose;

ALTER TABLE platform.media_assets
    ADD CONSTRAINT ck_media_purpose
    CHECK (purpose IN ('ACCOUNT_AVATAR', 'ORGANIZATION_LOGO', 'QUESTION_CONTENT'));
