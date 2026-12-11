import AxeBuilder from "@axe-core/playwright";
import { expect, test, type APIRequestContext } from "@playwright/test";
import { randomUUID } from "node:crypto";
import { ACCOUNTS, DEV_PASSWORD, type AccountName } from "../fixtures/accounts";
import { AppShell } from "../pages/app-shell.page";
import { LoginPage } from "../pages/login.page";
import { NotesPage } from "../pages/notes.page";

const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";

type NoteDto = {
  id: number;
  authorId: number;
  authorName: string;
  entryDate: string;
  title: string;
  body: string;
  isPrivate: boolean;
};

async function loginApi(request: APIRequestContext, account: AccountName): Promise<string> {
  const response = await request.post(`${BACKEND_URL}/api/v1/auth/login`, {
    data: { email: ACCOUNTS[account].email, password: DEV_PASSWORD },
  });
  expect(response.status()).toBe(200);
  const body = (await response.json()) as { accessToken: string };
  return body.accessToken;
}

async function createNoteApi(
  request: APIRequestContext,
  token: string,
  payload: { entryDate: string; title: string; body: string; isPrivate?: boolean },
): Promise<NoteDto> {
  const response = await request.post(`${BACKEND_URL}/api/v1/notes`, {
    headers: { Authorization: `Bearer ${token}` },
    data: payload,
  });
  expect(response.status()).toBe(201);
  return (await response.json()) as NoteDto;
}

async function deleteNoteApi(request: APIRequestContext, token: string, id: number): Promise<void> {
  await request.delete(`${BACKEND_URL}/api/v1/notes/${id}`, {
    headers: { Authorization: `Bearer ${token}` },
  });
}

test.describe("Diary notes", { tag: "@regression" }, () => {
  test("TC-NOTE-001 recruit creates private (default) and shared notes, edits and deletes own note", async ({
    page,
    request,
  }) => {
    const token = await loginApi(request, "recruit");
    const runId = randomUUID().slice(0, 8);
    const createdIds: number[] = [];

    try {
      await new LoginPage(page).loginAs("recruit");
      await new AppShell(page).expectSignedInAs("RECRUIT");

      const notesPage = new NotesPage(page);
      await notesPage.goto();

      // Verify private checkbox is checked by default when creating a note
      const privateTitle = `Private reflection ${runId}`;
      const privateBody = `Personal onboarding thoughts for ${runId}.`;
      await notesPage.openNewNoteModal();
      await expect(notesPage.privateToggle).toBeChecked();
      await expect(notesPage.privacyHint).toContainText("Private");
      const createPrivateResponse = page.waitForResponse(
        (res) => res.url().includes("/api/v1/notes") && res.request().method() === "POST",
      );
      await notesPage.fillAndSubmitForm({
        entryDate: "2026-03-15",
        title: privateTitle,
        body: privateBody,
      });
      const privateNote = (await (await createPrivateResponse).json()) as NoteDto;
      createdIds.push(privateNote.id);
      await expect(notesPage.feedback).toContainText("Note created.");

      // Create a shared note by unchecking the private toggle
      const sharedTitle = `Shared milestone ${runId}`;
      const sharedBody = `Completed environment setup for ${runId}.`;
      const sharedId = await notesPage.createNote({
        entryDate: "2026-03-16",
        title: sharedTitle,
        body: sharedBody,
        isPrivate: false,
      });
      createdIds.push(sharedId);

      // Filter by runId to isolate our two notes cleanly
      await notesPage.applyFilters({ q: runId });
      await expect(notesPage.noteRow(privateNote.id)).toBeVisible();
      await expect(notesPage.noteVisibility(privateNote.id)).toHaveText("Private");
      await expect(notesPage.noteRow(sharedId)).toBeVisible();
      await expect(notesPage.noteVisibility(sharedId)).toHaveText("Shared");

      // View note detail modal
      await notesPage.noteViewButton(privateNote.id).click();
      await expect(notesPage.detailModal).toBeVisible();
      await expect(notesPage.detailVisibility).toHaveText("Private");
      await expect(notesPage.detailBody).toHaveText(privateBody);
      await expect(notesPage.detailEdit).toBeVisible();
      await expect(notesPage.detailDelete).toBeVisible();
      await notesPage.detailClose.click();
      await expect(notesPage.detailModal).toHaveCount(0);

      // Edit own note
      const updatedTitle = `Updated reflection ${runId}`;
      const updatedBody = `Revised onboarding reflection for ${runId}.`;
      await notesPage.editNote(privateNote.id, {
        entryDate: "2026-03-17",
        title: updatedTitle,
        body: updatedBody,
        isPrivate: true,
      });
      await expect(notesPage.noteTitle(privateNote.id)).toHaveText(updatedTitle);
      await expect(notesPage.noteDate(privateNote.id)).toHaveText("2026-03-17");

      // Delete own note
      await notesPage.deleteNote(privateNote.id);
      await expect(notesPage.noteRow(privateNote.id)).toHaveCount(0);
      await expect(notesPage.noteRow(sharedId)).toBeVisible();
    } finally {
      for (const id of createdIds) {
        await deleteNoteApi(request, token, id);
      }
    }
  });

  test("TC-NOTE-002 recruit searches and filters notes by query and date range", async ({ page, request }) => {
    const token = await loginApi(request, "recruit");
    const runId = randomUUID().slice(0, 8);
    const createdIds: number[] = [];

    try {
      const earlyNote = await createNoteApi(request, token, {
        entryDate: "2026-01-10",
        title: `Kickoff meeting ${runId}`,
        body: `Met the onboarding buddy and reviewed goals ${runId}.`,
        isPrivate: true,
      });
      createdIds.push(earlyNote.id);

      const midNote = await createNoteApi(request, token, {
        entryDate: "2026-02-15",
        title: `Architecture walkthrough ${runId}`,
        body: `Deep dive into Spring Boot and Next.js ${runId}.`,
        isPrivate: false,
      });
      createdIds.push(midNote.id);

      const lateNote = await createNoteApi(request, token, {
        entryDate: "2026-03-20",
        title: `First PR shipped ${runId}`,
        body: `Merged initial feature branch ${runId}.`,
        isPrivate: true,
      });
      createdIds.push(lateNote.id);

      await new LoginPage(page).loginAs("recruit");
      await new AppShell(page).expectSignedInAs("RECRUIT");

      const notesPage = new NotesPage(page);
      await notesPage.goto();

      // Search by query matching title/body
      await notesPage.applyFilters({ q: `Architecture walkthrough ${runId}` });
      await expect(notesPage.noteRow(midNote.id)).toBeVisible();
      await expect(notesPage.noteRow(earlyNote.id)).toHaveCount(0);
      await expect(notesPage.noteRow(lateNote.id)).toHaveCount(0);

      // Filter by query + date range covering only early and mid notes
      await notesPage.applyFilters({ q: runId, from: "2026-01-01", to: "2026-02-28" });
      await expect(notesPage.noteRow(earlyNote.id)).toBeVisible();
      await expect(notesPage.noteRow(midNote.id)).toBeVisible();
      await expect(notesPage.noteRow(lateNote.id)).toHaveCount(0);

      // Narrow date range to only the late note
      await notesPage.applyFilters({ q: runId, from: "2026-03-01", to: "2026-03-31" });
      await expect(notesPage.noteRow(lateNote.id)).toBeVisible();
      await expect(notesPage.noteRow(earlyNote.id)).toHaveCount(0);
      await expect(notesPage.noteRow(midNote.id)).toHaveCount(0);

      // Search with no matches shows empty state and Clear filters resets
      await notesPage.applyFilters({ q: `no-match-${runId}` });
      await expect(notesPage.emptyState).toBeVisible();
      await notesPage.emptyClearButton.click();
      await expect(notesPage.searchInput).toHaveValue("");
      await expect(notesPage.fromInput).toHaveValue("");
      await expect(notesPage.toInput).toHaveValue("");
    } finally {
      for (const id of createdIds) {
        await deleteNoteApi(request, token, id);
      }
    }
  });

  test("TC-NOTE-003 manager sees only recruit shared note without edit or delete actions", async ({
    page,
    request,
  }) => {
    const recruitToken = await loginApi(request, "recruit");
    const runId = randomUUID().slice(0, 8);
    const createdIds: number[] = [];

    try {
      const privateNote = await createNoteApi(request, recruitToken, {
        entryDate: "2026-03-18",
        title: `Recruit secret ${runId}`,
        body: `Only Riley should see this private entry ${runId}.`,
        isPrivate: true,
      });
      createdIds.push(privateNote.id);

      const sharedNote = await createNoteApi(request, recruitToken, {
        entryDate: "2026-03-18",
        title: `Recruit shared update ${runId}`,
        body: `Weekly progress shared with Morgan ${runId}.`,
        isPrivate: false,
      });
      createdIds.push(sharedNote.id);

      await new LoginPage(page).loginAs("manager");
      await new AppShell(page).expectSignedInAs("MANAGER");

      const notesPage = new NotesPage(page);
      await notesPage.goto();
      await notesPage.applyFilters({ q: runId });

      // Manager sees ONLY the shared note, NOT the private note
      await expect(notesPage.noteRow(sharedNote.id)).toBeVisible();
      await expect(notesPage.noteVisibility(sharedNote.id)).toHaveText("Shared");
      await expect(notesPage.noteRow(privateNote.id)).toHaveCount(0);

      // Manager has View button, and NO Edit or Delete buttons on recruit's note
      await expect(notesPage.noteViewButton(sharedNote.id)).toBeVisible();
      await expect(notesPage.noteEditButton(sharedNote.id)).toHaveCount(0);
      await expect(notesPage.noteDeleteButton(sharedNote.id)).toHaveCount(0);

      // Detail modal for recruit's note also hides Edit and Delete buttons
      await notesPage.noteViewButton(sharedNote.id).click();
      await expect(notesPage.detailModal).toBeVisible();
      await expect(notesPage.detailBody).toHaveText(sharedNote.body);
      await expect(notesPage.detailEdit).toHaveCount(0);
      await expect(notesPage.detailDelete).toHaveCount(0);
      await notesPage.detailClose.click();
    } finally {
      for (const id of createdIds) {
        await deleteNoteApi(request, recruitToken, id);
      }
    }
  });

  test("TC-NOTE-004 admin cannot see recruit private note", async ({ page, request }) => {
    const recruitToken = await loginApi(request, "recruit");
    const runId = randomUUID().slice(0, 8);
    const createdIds: number[] = [];

    try {
      const privateNote = await createNoteApi(request, recruitToken, {
        entryDate: "2026-03-19",
        title: `Admin forbidden private ${runId}`,
        body: `Confidential recruit diary entry ${runId}.`,
        isPrivate: true,
      });
      createdIds.push(privateNote.id);

      await new LoginPage(page).loginAs("admin");
      await new AppShell(page).expectSignedInAs("ADMIN");

      const notesPage = new NotesPage(page);
      await notesPage.goto();
      await notesPage.applyFilters({ q: runId });

      await expect(notesPage.noteRow(privateNote.id)).toHaveCount(0);
      await expect(notesPage.emptyState).toBeVisible();

      // Direct API request by admin for the recruit's private note returns 404
      const adminToken = await loginApi(request, "admin");
      const directRes = await request.get(`${BACKEND_URL}/api/v1/notes/${privateNote.id}`, {
        headers: { Authorization: `Bearer ${adminToken}` },
      });
      expect(directRes.status()).toBe(404);
    } finally {
      for (const id of createdIds) {
        await deleteNoteApi(request, recruitToken, id);
      }
    }
  });

  test("TC-NOTE-005 notes page has no serious accessibility violations", async ({ page }) => {
    await new LoginPage(page).loginAs("recruit");
    await new AppShell(page).expectSignedInAs("RECRUIT");

    const notesPage = new NotesPage(page);
    await notesPage.goto();
    const results = await new AxeBuilder({ page }).analyze();
    const serious = results.violations.filter((v) => v.impact === "serious" || v.impact === "critical");
    expect(serious).toEqual([]);
  });
});
