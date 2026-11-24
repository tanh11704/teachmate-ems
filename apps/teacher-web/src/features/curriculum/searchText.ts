/** Accent-insensitive text, so “dao ham” finds “đạo hàm”. */
export function plain(text: string) {
  return text
    .normalize("NFD")
    .replace(/\p{Diacritic}/gu, "")
    .toLowerCase()
    .replace(/đ/g, "d")
    .trim();
}
