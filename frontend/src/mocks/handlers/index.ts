import { authHandlers } from "./auth";
import { healthHandlers } from "./health";
import { tasksHandlers } from "./tasks";

/** Mock handlers mirror docs/openapi.yaml so the UI can run without the backend; add one file per feature. */
export const handlers = [...healthHandlers, ...authHandlers, ...tasksHandlers];
