const points = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });

export const formatPoints = (score: number) => points.format(score);
