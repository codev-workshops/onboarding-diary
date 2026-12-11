import { authHandlers } from "./auth";
import { feedbackHandlers } from "./feedback";
import { healthHandlers } from "./health";

/** Mock handlers mirror docs/openapi.yaml so the UI can run without the backend; add one file per feature. */
export const handlers = [...healthHandlers, ...authHandlers, ...feedbackHandlers];
