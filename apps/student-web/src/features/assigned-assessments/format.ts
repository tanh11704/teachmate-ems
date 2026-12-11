const vietnamTime = new Intl.DateTimeFormat("vi-VN", {
  dateStyle: "medium",
  timeStyle: "short",
  timeZone: "Asia/Ho_Chi_Minh",
});

export function dateTime(iso: string) {
  return vietnamTime.format(new Date(iso));
}

export function duration(seconds: number) {
  if (seconds === 0) return "Không giới hạn thời gian";
  if (seconds < 60) return `${seconds} giây`;
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) return `${minutes} phút`;
  const hours = Math.floor(minutes / 60);
  const remainder = minutes % 60;
  return remainder === 0 ? `${hours} giờ` : `${hours} giờ ${remainder} phút`;
}

export function attempts(remaining: number, max: number) {
  return `Còn ${remaining}/${max} lượt`;
}
