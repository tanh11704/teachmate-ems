export const roleNames: Record<string, string> = {
  ORG_OWNER: "Chủ sở hữu",
  ORG_MANAGER: "Quản lý tổ chức",
  TEACHER: "Giáo viên",
  REVIEWER: "Người duyệt",
};

export function formatDate(value: string) {
  return new Intl.DateTimeFormat("vi-VN", {
    dateStyle: "short",
    timeStyle: "short",
    timeZone: "Asia/Ho_Chi_Minh",
  }).format(new Date(value));
}

export function messageOf(reason: unknown) {
  return reason instanceof Error ? reason.message : "Đã có lỗi xảy ra. Vui lòng thử lại.";
}
