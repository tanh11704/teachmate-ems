package com.ems.teachmate.marketplace.application.service;

import java.util.regex.Pattern;

/** Projects authored text without attachment markup or link destinations. */
final class CatalogText {
  private static final Pattern MEDIA =
      Pattern.compile(
          "(?i)!\\[|<\\s*(?:img|picture|audio|video|source|iframe|object|embed)\\b"
              + "|(?:import-media|data|blob):|/(?:media|question-images|question-imports|storage)/");
  private static final Pattern IMAGE =
      Pattern.compile("!\\[[^\\r\\n\\]]*\\](?:\\([^\\r\\n)]*\\)|\\[[^\\r\\n\\]]*\\])?");
  private static final Pattern LINK = Pattern.compile("\\[([^\\r\\n\\]]*)\\]\\([^\\r\\n)]*\\)");
  private static final Pattern MARKUP = Pattern.compile("<[/!?a-zA-Z][^>]*>");
  private static final Pattern URL =
      Pattern.compile(
          "(?i)(?:(?:[a-z][a-z0-9+.-]*:)?//|(?:data|blob):"
              + "|/(?:api|media|storage|question-images|question-imports)/"
              + "|www\\.)[^\\s<>\"']*");

  private CatalogText() {}

  static boolean hasMedia(String text) {
    return text != null && MEDIA.matcher(text).find();
  }

  static String withoutLinks(String text) {
    if (text == null) return null;
    String cleaned = IMAGE.matcher(text).replaceAll("");
    cleaned = LINK.matcher(cleaned).replaceAll("$1");
    cleaned = MARKUP.matcher(cleaned).replaceAll("");
    return URL.matcher(cleaned).replaceAll("").strip();
  }
}
