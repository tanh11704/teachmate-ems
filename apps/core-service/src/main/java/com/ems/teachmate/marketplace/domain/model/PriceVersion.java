package com.ems.teachmate.marketplace.domain.model;

import com.ems.teachmate.marketplace.domain.exception.QuestionPackListingException;
import java.time.Instant;
import java.util.UUID;

public record PriceVersion(
    UUID id,
    int version,
    long amount,
    Currency currency,
    LicenseType licenseType,
    String licenseTerms,
    String changeNote,
    UUID createdBy,
    Instant createdAt) {

  public PriceVersion {
    if (amount <= 0)
      throw new QuestionPackListingException(
          "/amount", "PACK_PRICE_INVALID", "Giá phải lớn hơn 0.");
    if (currency == null)
      throw new QuestionPackListingException(
          "/currency", "PACK_CURRENCY_INVALID", "Chọn tiền tệ VND.");
    if (licenseTerms == null
        || licenseTerms.isBlank()
        || licenseTerms.codePointCount(0, licenseTerms.length()) > 10000)
      throw new QuestionPackListingException(
          "/licenseTerms",
          "PACK_LICENSE_TERMS_INVALID",
          "Nhập điều khoản sử dụng dài tối đa 10.000 ký tự.");
    if (changeNote != null && changeNote.codePointCount(0, changeNote.length()) > 500)
      throw new QuestionPackListingException(
          "/changeNote", "PACK_PRICE_NOTE_INVALID", "Ghi chú thay đổi dài tối đa 500 ký tự.");
  }

  public enum Currency {
    VND
  }

  public enum LicenseType {
    STANDARD
  }
}
