ALTER TABLE marketplace.question_pack_listings
  ADD COLUMN grade_level SMALLINT CHECK (grade_level BETWEEN 1 AND 12),
  ADD COLUMN coverage VARCHAR(2000);

-- Initialize the existing marketplace projection from the exact published versions.
-- The publication trigger also rejects updates to already-unlisted listings.
ALTER TABLE marketplace.question_pack_listings DISABLE TRIGGER question_pack_listings_guard;
UPDATE marketplace.question_pack_listings AS listing
SET coverage = version.snapshot->>'coverage'
FROM questionbank.question_pack_versions AS version
WHERE (version.workspace_id, version.pack_id, version.pack_version) =
      (listing.workspace_id, listing.pack_id, listing.pack_version);
ALTER TABLE marketplace.question_pack_listings ENABLE TRIGGER question_pack_listings_guard;
ALTER TABLE marketplace.question_pack_listings ALTER COLUMN coverage SET NOT NULL;

ALTER TABLE marketplace.question_pack_listing_audit
  DROP CONSTRAINT question_pack_listing_audit_action_check,
  ADD CONSTRAINT question_pack_listing_audit_action_check
    CHECK (action IN ('PUBLISHED', 'PRICE_VERSION_CREATED', 'UNLISTED', 'GRADE_CHANGED')),
  ADD COLUMN previous_grade_level SMALLINT CHECK (previous_grade_level BETWEEN 1 AND 12),
  ADD COLUMN new_grade_level SMALLINT CHECK (new_grade_level BETWEEN 1 AND 12),
  ADD CONSTRAINT question_pack_listing_grade_audit_check CHECK (
    (action = 'GRADE_CHANGED' AND previous_grade_level IS DISTINCT FROM new_grade_level)
    OR (action <> 'GRADE_CHANGED' AND previous_grade_level IS NULL AND new_grade_level IS NULL));
