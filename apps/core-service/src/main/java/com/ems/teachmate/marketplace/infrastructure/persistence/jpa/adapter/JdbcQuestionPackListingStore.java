package com.ems.teachmate.marketplace.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.marketplace.application.port.out.QuestionPackListingStore;
import com.ems.teachmate.marketplace.domain.model.ListingStatus;
import com.ems.teachmate.marketplace.domain.model.PriceVersion;
import com.ems.teachmate.marketplace.domain.model.QuestionPackListing;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.Page;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JdbcQuestionPackListingStore implements QuestionPackListingStore {
  private static final String SELECT_LISTING =
      """
      SELECT workspace_id, pack_id, pack_version, title, subject, question_count, cover_media_id,
        status, current_price_version, published_by, published_at, unlisted_by, unlisted_at,
        unlist_reason, updated_at, coverage, grade_level
      FROM marketplace.question_pack_listings WHERE workspace_id=?
      """;

  private final JdbcTemplate jdbc;

  @Override
  public Optional<QuestionPackListing> find(UUID workspaceId, UUID packId, boolean lock) {
    String sql = SELECT_LISTING + " AND pack_id=?" + (lock ? " FOR UPDATE" : "");
    return jdbc.query(sql, JdbcQuestionPackListingStore::readListing, workspaceId, packId).stream()
        .findFirst();
  }

  @Override
  public Page<QuestionPackListing> list(
      UUID workspaceId, ListingStatus status, int page, int size) {
    String order = " ORDER BY published_at DESC, pack_id DESC LIMIT ? OFFSET ?";
    long offset = (long) page * size;
    List<QuestionPackListing> rows =
        status == null
            ? jdbc.query(
                SELECT_LISTING + order,
                JdbcQuestionPackListingStore::readListing,
                workspaceId,
                size + 1,
                offset)
            : jdbc.query(
                SELECT_LISTING + " AND status=?" + order,
                JdbcQuestionPackListingStore::readListing,
                workspaceId,
                status.name(),
                size + 1,
                offset);
    return new Page<>(rows.subList(0, Math.min(rows.size(), size)), rows.size() > size);
  }

  @Override
  public void insert(QuestionPackListing listing) {
    jdbc.update(
        """
        INSERT INTO marketplace.question_pack_listings
          (workspace_id, pack_id, pack_version, title, subject, question_count, cover_media_id,
           status, current_price_version, published_by, published_at, updated_at, coverage, grade_level)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """,
        listing.workspaceId(),
        listing.packId(),
        listing.packVersion(),
        listing.title(),
        listing.subject(),
        listing.questionCount(),
        listing.coverMediaId(),
        listing.status().name(),
        listing.currentPriceVersion(),
        listing.publishedBy(),
        Timestamp.from(listing.publishedAt()),
        Timestamp.from(listing.updatedAt()),
        listing.coverage(),
        listing.gradeLevel());
  }

  @Override
  public void update(QuestionPackListing listing) {
    jdbc.update(
        """
        UPDATE marketplace.question_pack_listings
        SET status=?, current_price_version=?, unlisted_by=?, unlisted_at=?, unlist_reason=?,
          updated_at=?, grade_level=?
        WHERE workspace_id=? AND pack_id=?
        """,
        listing.status().name(),
        listing.currentPriceVersion(),
        listing.unlistedBy(),
        listing.unlistedAt() == null ? null : Timestamp.from(listing.unlistedAt()),
        listing.unlistReason(),
        Timestamp.from(listing.updatedAt()),
        listing.gradeLevel(),
        listing.workspaceId(),
        listing.packId());
  }

  @Override
  public void appendPriceVersion(UUID workspaceId, UUID packId, PriceVersion price) {
    jdbc.update(
        """
        INSERT INTO marketplace.question_pack_price_versions
          (id, workspace_id, pack_id, version, amount, currency, license_type, license_terms,
           change_note, created_by, created_at)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """,
        price.id(),
        workspaceId,
        packId,
        price.version(),
        price.amount(),
        price.currency().name(),
        price.licenseType().name(),
        price.licenseTerms(),
        price.changeNote(),
        price.createdBy(),
        Timestamp.from(price.createdAt()));
  }

  @Override
  public List<PriceVersion> priceVersions(UUID workspaceId, UUID packId, int throughVersion) {
    return jdbc.query(
        """
        SELECT id, version, amount, currency, license_type, license_terms, change_note, created_by,
          created_at
        FROM marketplace.question_pack_price_versions
        WHERE workspace_id=? AND pack_id=? AND version<=?
        ORDER BY version DESC
        """,
        (row, index) ->
            new PriceVersion(
                row.getObject("id", UUID.class),
                row.getInt("version"),
                row.getLong("amount"),
                PriceVersion.Currency.valueOf(row.getString("currency")),
                PriceVersion.LicenseType.valueOf(row.getString("license_type")),
                row.getString("license_terms"),
                row.getString("change_note"),
                row.getObject("created_by", UUID.class),
                row.getTimestamp("created_at").toInstant()),
        workspaceId,
        packId,
        throughVersion);
  }

  @Override
  public void audit(
      QuestionPackListing listing, UUID actor, Instant at, Action action, String reason) {
    jdbc.update(
        """
        INSERT INTO marketplace.question_pack_listing_audit
          (workspace_id, pack_id, actor_id, occurred_at, action, price_version, reason)
        VALUES (?, ?, ?, ?, ?, ?, ?)
        """,
        listing.workspaceId(),
        listing.packId(),
        actor,
        Timestamp.from(at),
        action.name(),
        listing.currentPriceVersion(),
        reason);
  }

  @Override
  public void auditGrade(
      QuestionPackListing listing, UUID actor, Instant at, Integer previousGrade) {
    jdbc.update(
        """
        INSERT INTO marketplace.question_pack_listing_audit
          (workspace_id, pack_id, actor_id, occurred_at, action, price_version,
           previous_grade_level, new_grade_level)
        VALUES (?, ?, ?, ?, 'GRADE_CHANGED', ?, ?, ?)
        """,
        listing.workspaceId(),
        listing.packId(),
        actor,
        Timestamp.from(at),
        listing.currentPriceVersion(),
        previousGrade,
        listing.gradeLevel());
  }

  private static QuestionPackListing readListing(ResultSet row, int index) throws SQLException {
    Timestamp unlistedAt = row.getTimestamp("unlisted_at");
    return new QuestionPackListing(
        row.getObject("workspace_id", UUID.class),
        row.getObject("pack_id", UUID.class),
        row.getInt("pack_version"),
        row.getString("title"),
        row.getString("subject"),
        row.getInt("question_count"),
        row.getObject("cover_media_id", UUID.class),
        ListingStatus.valueOf(row.getString("status")),
        row.getInt("current_price_version"),
        row.getObject("published_by", UUID.class),
        row.getTimestamp("published_at").toInstant(),
        row.getObject("unlisted_by", UUID.class),
        unlistedAt == null ? null : unlistedAt.toInstant(),
        row.getString("unlist_reason"),
        row.getTimestamp("updated_at").toInstant(),
        row.getString("coverage"),
        row.getObject("grade_level", Integer.class));
  }
}
