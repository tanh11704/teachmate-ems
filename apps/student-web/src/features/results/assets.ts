import { attemptReadyAssets } from "../exam-session/assets";
import { notificationAssets } from "../notifications/assets";

export const resultAssets = {
  pending: attemptReadyAssets.hero,
  released: notificationAssets.inbox,
};
