import { authHandlers } from "./auth";
import { dashboardHandlers } from "./dashboard";
import { feedbackHandlers } from "./feedback";
import { healthHandlers } from "./health";
import { issuesHandlers } from "./issues";
import { notesHandlers } from "./notes";
import { searchHandlers } from "./search";
import { tasksHandlers } from "./tasks";
import { usersHandlers } from "./users";

/** Mock handlers mirror docs/openapi.yaml so the UI can run without the backend; add one file per feature. */
export const handlers = [
  ...healthHandlers,
  ...authHandlers,
  ...usersHandlers,
  ...tasksHandlers,
  ...issuesHandlers,
  ...feedbackHandlers,
  ...notesHandlers,
  ...dashboardHandlers,
  ...searchHandlers,
];
