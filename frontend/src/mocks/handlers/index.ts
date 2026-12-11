import { authHandlers } from "./auth";
import { dashboardHandlers } from "./dashboard";
import { healthHandlers } from "./health";

/** Mock handlers mirror docs/openapi.yaml so the UI can run without the backend; add one file per feature. */
export const handlers = [...healthHandlers, ...authHandlers, ...dashboardHandlers];
