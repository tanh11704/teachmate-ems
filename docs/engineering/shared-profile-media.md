# Shared profile media

Profile images use one reusable media contract for account avatars and organization logos.

## Storage model

- PostgreSQL stores metadata, ownership, purpose and profile references only.
- MinIO/S3-compatible object storage stores binary content in the private `teachmate-profile-media` bucket.
- Public image reads are proxied through opaque media IDs; object-storage credentials and keys are never exposed.
- Test environments use an in-memory storage adapter through the same application port.
- Missing references resolve to versioned system SVG defaults under `/profile-defaults/`.

## API flow

1. Upload PNG or JPEG with `POST /api/v1/media/profile-images` and a purpose.
2. Preview the returned URL.
3. Attach its `mediaId` with `PUT /api/v1/auth/me/avatar` or an organization profile request.
4. Replacing or removing a profile image restores the default and allows the old asset to be deleted.

Organization uploads for an existing workspace include `X-Tenant-Id` and require
`ORGANIZATION_MANAGE`. Account avatars are bound to the authenticated account. Assigning or deleting
another account's media is rejected.

## Local environment

`make dev` (via `make setup`), `make dev-infra`, `make stack` and `make stack-observability` enable the Compose `objects` profile.
`make down` keeps the `teachmate_teachmate-minio-data` volume, and `make reset` deletes it. See [Hạ tầng local](../../README.md#hạ-tầng-local).

Required local configuration is generated from `.env.example`:

- `MINIO_ROOT_USER`
- `MINIO_ROOT_PASSWORD`
- `MINIO_ENDPOINT`
- `MINIO_MEDIA_BUCKET`
- `MEDIA_STORAGE_PROVIDER=minio`

Accepted profile images are PNG and JPEG. The upload protection layer checks the filename, declared
MIME type, binary signature and configured size limit before an object is stored.
