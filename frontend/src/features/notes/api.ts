import createClient from "openapi-fetch";
import { authFetch } from "@/lib/api/client";
import { unwrap, type ProblemDetail } from "@/lib/api/errors";

export type Note = {
  id: number;
  authorId: number;
  authorName: string;
  entryDate: string;
  title: string;
  body: string;
  isPrivate: boolean;
  createdAt: string;
  updatedAt: string;
};

export type NoteRequest = {
  entryDate: string;
  title: string;
  body: string;
  isPrivate: boolean;
};

export type NotePage = {
  items: Note[];
  page: number;
  size: number;
  totalElements: number;
};

export type ListNotesParams = {
  authorId?: number;
  from?: string;
  to?: string;
  q?: string;
  page?: number;
  size?: number;
  sort?: string;
};

type ProblemResponse = {
  content: { "application/problem+json": ProblemDetail };
};

export interface NotesPaths {
  "/api/v1/notes": {
    get: {
      parameters: {
        query?: ListNotesParams;
      };
      responses: {
        200: { content: { "application/json": NotePage } };
        401: ProblemResponse;
      };
    };
    post: {
      requestBody: {
        content: { "application/json": NoteRequest };
      };
      responses: {
        201: { content: { "application/json": Note } };
        400: ProblemResponse;
        401: ProblemResponse;
      };
    };
  };
  "/api/v1/notes/{id}": {
    get: {
      parameters: {
        path: { id: number };
      };
      responses: {
        200: { content: { "application/json": Note } };
        401: ProblemResponse;
        404: ProblemResponse;
      };
    };
    put: {
      parameters: {
        path: { id: number };
      };
      requestBody: {
        content: { "application/json": NoteRequest };
      };
      responses: {
        200: { content: { "application/json": Note } };
        400: ProblemResponse;
        401: ProblemResponse;
        403: ProblemResponse;
        404: ProblemResponse;
      };
    };
    delete: {
      parameters: {
        path: { id: number };
      };
      responses: {
        204: { content?: never };
        401: ProblemResponse;
        403: ProblemResponse;
        404: ProblemResponse;
      };
    };
  };
}

const baseUrl =
  typeof window === "undefined" ? (process.env.BACKEND_URL ?? "http://localhost:8080") : window.location.origin;

export const notesClient = createClient<NotesPaths>({
  baseUrl,
  fetch: (request) => authFetch(request),
});

export function listNotes(params: ListNotesParams = {}) {
  const query: ListNotesParams = {};
  if (params.authorId !== undefined) query.authorId = params.authorId;
  if (params.from) query.from = params.from;
  if (params.to) query.to = params.to;
  if (params.q) query.q = params.q;
  if (params.page !== undefined) query.page = params.page;
  if (params.size !== undefined) query.size = params.size;
  if (params.sort) query.sort = params.sort;
  return unwrap(notesClient.GET("/api/v1/notes", { params: { query } }));
}

export function getNote(id: number) {
  return unwrap(notesClient.GET("/api/v1/notes/{id}", { params: { path: { id } } }));
}

export function createNote(body: NoteRequest) {
  return unwrap(notesClient.POST("/api/v1/notes", { body }));
}

export function updateNote(id: number, body: NoteRequest) {
  return unwrap(notesClient.PUT("/api/v1/notes/{id}", { params: { path: { id } }, body }));
}

export function deleteNote(id: number) {
  return unwrap(notesClient.DELETE("/api/v1/notes/{id}", { params: { path: { id } } }));
}
