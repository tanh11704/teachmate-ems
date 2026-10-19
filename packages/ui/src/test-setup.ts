import { MotionGlobalConfig } from "framer-motion";

// Exit animations keep elements mounted for their duration; tests assert on the settled DOM.
MotionGlobalConfig.skipAnimations = true;
