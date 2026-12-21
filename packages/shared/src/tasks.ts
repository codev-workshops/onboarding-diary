import { z } from 'zod';
import { IsoDate } from './dates.js';
import {
  csvEnum,
  EntryDate,
  EntryOwner,
  FROM_AFTER_TO,
  fromBeforeTo,
  ListQueryBase,
  listResponse,
  optionalText,
} from './entries.js';
import { Priority, TaskCategory, TaskStatus } from './enums.js';

export const TASK_TITLE_MAX = 120;
export const TASK_DESCRIPTION_MAX = 2000;

export const TaskTitle = z
  .string()
  .trim()
  .min(3, 'Must be at least 3 characters')
  .max(TASK_TITLE_MAX, `Must be at most ${TASK_TITLE_MAX} characters`);

const taskFields = {
  date: EntryDate,
  title: TaskTitle,
  description: optionalText(TASK_DESCRIPTION_MAX).optional(),
  category: TaskCategory,
  status: TaskStatus,
  priority: Priority,
};

export const CreateTaskRequest = z.strictObject(taskFields);
export type CreateTaskRequest = z.infer<typeof CreateTaskRequest>;

export const UpdateTaskRequest = z.strictObject(taskFields).partial();
export type UpdateTaskRequest = z.infer<typeof UpdateTaskRequest>;

export const TaskSort = z.enum(['date:desc', 'date:asc', 'priority:desc', 'createdAt:desc']);
export type TaskSort = z.infer<typeof TaskSort>;

export const TASK_SORT_LABELS: Record<TaskSort, string> = {
  'date:desc': 'Newest first',
  'date:asc': 'Oldest first',
  'priority:desc': 'Highest priority',
  'createdAt:desc': 'Recently added',
};

export const TaskListQuery = ListQueryBase.extend({
  category: csvEnum(TaskCategory).optional(),
  status: csvEnum(TaskStatus).optional(),
  priority: csvEnum(Priority).optional(),
  sort: TaskSort.default('date:desc'),
}).refine(fromBeforeTo, FROM_AFTER_TO);
export type TaskListQuery = z.output<typeof TaskListQuery>;

export const Task = z.object({
  id: z.uuid(),
  owner: EntryOwner,
  date: IsoDate,
  title: z.string(),
  description: z.string().nullable(),
  category: TaskCategory,
  status: TaskStatus,
  priority: Priority,
  createdAt: z.iso.datetime(),
  updatedAt: z.iso.datetime(),
});
export type Task = z.infer<typeof Task>;

export const TaskResponse = z.object({ data: Task });
export type TaskResponse = z.infer<typeof TaskResponse>;

export const TaskListResponse = listResponse(Task);
export type TaskListResponse = z.infer<typeof TaskListResponse>;
