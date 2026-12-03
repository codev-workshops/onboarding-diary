import { useCallback, useEffect, useState } from "react";
import { Link as RouterLink, useNavigate, useParams } from "react-router-dom";
import axios from "axios";
import {
  Alert,
  Box,
  Breadcrumbs,
  Button,
  Chip,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogContentText,
  DialogTitle,
  Divider,
  Link,
  MenuItem,
  Paper,
  Stack,
  TextField,
  Typography,
} from "@mui/material";
import { useAuth } from "../../auth/AuthContext";
import { extractErrorMessage } from "../../api/client";
import type { ApiErrorEnvelope } from "../../api/types";
import { listTaskCategories, type ReferenceItem } from "../../api/adminApi";
import { listTasks, type LinkedRecord } from "../../api/tasksApi";
import { fetchAllPages } from "../../api/pagination";
import { LinkedRecordsList } from "../../components/LinkedRecordsList";
import { DetailTabs } from "../../components/DetailTabs";
import { HistoryPanel } from "../../components/HistoryPanel";
import { CommentsPanel } from "../../components/CommentsPanel";
import {
  LinkRecordDialog,
  type LinkCandidate,
  type LinkSubmission,
} from "../../components/LinkRecordDialog";
import {
  deleteIssue,
  getIssue,
  linkTaskToIssue,
  listIssueTasks,
  unlinkTaskFromIssue,
  updateIssue,
  type IssueItem,
  type IssueSeverity,
  type IssueStatus,
} from "../../api/issuesApi";
import {
  formatIssueSeverity,
  formatIssueStatus,
  issueSeverityColor,
  issueStatusColor,
} from "./IssueLogPage";

export function IssueDetailPage() {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const { user } = useAuth();

  const [issue, setIssue] = useState<IssueItem | null>(null);
  const [commentCount, setCommentCount] = useState(0);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [conflict, setConflict] = useState(false);
  const [confirmAction, setConfirmAction] = useState<
    null | { kind: "DELETE" } | { kind: "PUBLISH" }
  >(null);
  const [resolveOpen, setResolveOpen] = useState(false);
  const [resolveNotes, setResolveNotes] = useState("");
  const [resolveError, setResolveError] = useState<string | null>(null);

  const [entryDate, setEntryDate] = useState("");
  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");
  const [severity, setSeverity] = useState<IssueSeverity>("MEDIUM");

  const [linkedTasks, setLinkedTasks] = useState<LinkedRecord[]>([]);
  const [linkOpen, setLinkOpen] = useState(false);
  const [taskCandidates, setTaskCandidates] = useState<LinkCandidate[]>([]);
  const [categories, setCategories] = useState<ReferenceItem[]>([]);
  const [unlinkTarget, setUnlinkTarget] = useState<LinkedRecord | null>(null);

  const loadIssue = useCallback(async () => {
    if (!id) return;
    setLoading(true);
    setError(null);
    setSuccess(null);
    setConflict(false);
    setConfirmAction(null);
    setResolveOpen(false);
    setResolveError(null);
    try {
      const data = await getIssue(id);
      setIssue(data);
      setEntryDate(data.entryDate);
      setTitle(data.title);
      setDescription(data.description);
      setSeverity(data.severity);
      setResolveNotes(data.resolutionNotes ?? "");
      setLinkedTasks(await listIssueTasks(id).catch(() => []));
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    void loadIssue();
  }, [loadIssue]);

  const isOwnerRecruit = Boolean(
    issue && user && user.role === "RECRUIT" && user.id === issue.ownerId,
  );
  const isEditable = Boolean(
    isOwnerRecruit && issue && issue.status !== "RESOLVED",
  );
  const canLink = Boolean(
    isOwnerRecruit &&
    issue &&
    (issue.status === "OPEN" || issue.status === "IN_PROGRESS"),
  );

  const openLinkDialog = async () => {
    try {
      const [tasks, cats] = await Promise.all([
        fetchAllPages((page, size) =>
          listTasks({
            status: ["DRAFT", "TODO", "IN_PROGRESS", "BLOCKED"],
            page,
            size,
          }),
        ),
        listTaskCategories(),
      ]);
      const linkedIds = new Set(linkedTasks.map((t) => t.id));
      setTaskCandidates(
        tasks
          .filter((t) => !linkedIds.has(t.id))
          .map((t) => ({ id: t.id, title: t.title, status: t.status })),
      );
      setCategories(cats);
    } catch {
      setTaskCandidates([]);
    }
    setLinkOpen(true);
  };

  const handleLink = async (submission: LinkSubmission) => {
    if (!issue) return;
    const updated = await linkTaskToIssue(issue.id, {
      ...(submission.kind === "existing" ? { taskId: submission.id } : {}),
      ...(submission.kind === "newTask" ? { newTask: submission.task } : {}),
      version: issue.version,
    });
    setIssue(updated);
    setLinkedTasks(await listIssueTasks(issue.id));
    setLinkOpen(false);
    setError(null);
    setSuccess(
      "Task linked. While this issue is open, the linked task stays Blocked.",
    );
  };

  const handleUnlink = async (record: LinkedRecord) => {
    if (!issue) return;
    setSaving(true);
    setError(null);
    setSuccess(null);
    try {
      const updated = await unlinkTaskFromIssue(
        issue.id,
        record.id,
        issue.version,
      );
      setIssue(updated);
      setLinkedTasks(await listIssueTasks(issue.id));
      setSuccess("Task unlinked.");
    } catch (err) {
      setError(extractErrorMessage(err, "Failed to unlink task."));
    } finally {
      setSaving(false);
    }
  };

  const handleMutationError = (err: unknown) => {
    if (
      axios.isAxiosError<ApiErrorEnvelope>(err) &&
      err.response?.data?.error?.code === "OPTIMISTIC_LOCK_CONFLICT"
    ) {
      setConflict(true);
    }
    setError(extractErrorMessage(err));
  };

  const handleSave = async () => {
    if (!issue) return;
    if (!title.trim() || !description.trim()) {
      setError("Title and description are required.");
      return;
    }
    setSaving(true);
    setError(null);
    setSuccess(null);
    setConflict(false);
    try {
      const updated = await updateIssue(issue.id, {
        entryDate,
        title: title.trim(),
        description: description.trim(),
        severity,
        version: issue.version,
      });
      setIssue(updated);
      setSuccess("Issue updated.");
    } catch (err) {
      handleMutationError(err);
    } finally {
      setSaving(false);
    }
  };

  const handleTransition = async (
    targetStatus: IssueStatus,
    notes?: string,
  ) => {
    if (!issue) return;
    setSaving(true);
    setError(null);
    setSuccess(null);
    setConflict(false);
    try {
      const updated = await updateIssue(issue.id, {
        entryDate,
        title: title.trim(),
        description: description.trim(),
        severity,
        status: targetStatus,
        resolutionNotes: notes,
        version: issue.version,
      });
      setIssue(updated);
      setResolveOpen(false);
      setSuccess(`Issue moved to ${formatIssueStatus(targetStatus)}.`);
    } catch (err) {
      handleMutationError(err);
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async () => {
    if (!issue) return;
    setSaving(true);
    setError(null);
    try {
      await deleteIssue(issue.id);
      navigate("/issues");
    } catch (err) {
      setError(extractErrorMessage(err));
      setSaving(false);
    }
  };

  const handleConfirmResolve = async () => {
    if (!resolveNotes.trim()) {
      setResolveError(
        "Resolution notes are required before resolving an issue.",
      );
      return;
    }
    setResolveError(null);
    await handleTransition("RESOLVED", resolveNotes.trim());
  };

  if (loading) {
    return (
      <Box sx={{ display: "flex", justifyContent: "center", py: 6 }}>
        <CircularProgress />
      </Box>
    );
  }

  if (!issue) {
    return (
      <Box>
        <Alert severity="error" sx={{ mb: 2 }}>
          {error ?? "Issue not found."}
        </Alert>
        <Button component={RouterLink} to="/issues" variant="outlined">
          Back to Issue Log
        </Button>
      </Box>
    );
  }

  return (
    <Box>
      <Breadcrumbs sx={{ mb: 1.5 }}>
        <Link
          component={RouterLink}
          to="/issues"
          underline="hover"
          color="inherit"
        >
          Issue Log
        </Link>
        <Typography color="text.primary">{issue.title}</Typography>
      </Breadcrumbs>

      <Stack
        direction={{ xs: "column", sm: "row" }}
        justifyContent="space-between"
        alignItems={{ xs: "flex-start", sm: "center" }}
        spacing={1}
        sx={{ mb: 2 }}
      >
        <Typography variant="h5" fontWeight={700}>
          {issue.title}
        </Typography>
        <Stack direction="row" spacing={1}>
          <Chip
            label={formatIssueSeverity(issue.severity)}
            color={issueSeverityColor(issue.severity)}
            variant="outlined"
          />
          <Chip
            label={formatIssueStatus(issue.status)}
            color={issueStatusColor(issue.status)}
          />
          <Chip label={`v${issue.version}`} size="small" variant="outlined" />
        </Stack>
      </Stack>

      {error && (
        <Alert
          severity="error"
          sx={{ mb: 2 }}
          action={
            conflict ? (
              <Button
                color="inherit"
                size="small"
                onClick={() => void loadIssue()}
              >
                Reload Latest
              </Button>
            ) : undefined
          }
        >
          {error}
        </Alert>
      )}
      {success && (
        <Alert severity="success" sx={{ mb: 2 }}>
          {success}
        </Alert>
      )}

      <Paper variant="outlined" sx={{ p: 2.5, mb: 2 }}>
        <Stack
          direction={{ xs: "column", sm: "row" }}
          spacing={4}
          useFlexGap
          flexWrap="wrap"
        >
          <Box>
            <Typography
              variant="caption"
              color="text.secondary"
              display="block"
              sx={{ mb: 0.5 }}
            >
              Owner (Recruit)
            </Typography>
            <Typography variant="body2" fontWeight={600}>
              {issue.ownerName} ({issue.ownerEmail})
            </Typography>
          </Box>
          <Box>
            <Typography
              variant="caption"
              color="text.secondary"
              display="block"
              sx={{ mb: 0.5 }}
            >
              Stamped Department / Manager
            </Typography>
            <Typography variant="body2" fontWeight={600}>
              {issue.departmentName ?? "Not stamped yet (Draft)"}
              {issue.managerName ? ` — ${issue.managerName}` : ""}
            </Typography>
          </Box>
          <Box>
            <Typography
              variant="caption"
              color="text.secondary"
              display="block"
              sx={{ mb: 0.5 }}
            >
              Entry Date
            </Typography>
            <Typography variant="body2" fontWeight={600}>
              {issue.entryDate}
            </Typography>
          </Box>
        </Stack>
      </Paper>

      <Paper variant="outlined" sx={{ p: 3 }}>
        {isEditable ? (
          <Stack spacing={2}>
            <Stack direction={{ xs: "column", sm: "row" }} spacing={2}>
              <TextField
                type="date"
                label="Entry Date"
                value={entryDate}
                onChange={(e) => setEntryDate(e.target.value)}
                slotProps={{ inputLabel: { shrink: true } }}
                fullWidth
              />
              <TextField
                select
                label="Severity"
                value={severity}
                onChange={(e) => setSeverity(e.target.value as IssueSeverity)}
                fullWidth
              >
                <MenuItem value="LOW">Low</MenuItem>
                <MenuItem value="MEDIUM">Medium</MenuItem>
                <MenuItem value="HIGH">High</MenuItem>
                <MenuItem value="CRITICAL">Critical</MenuItem>
              </TextField>
            </Stack>

            <TextField
              label="Title"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              inputProps={{ maxLength: 200 }}
              fullWidth
            />
            <TextField
              label="Description"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              multiline
              minRows={5}
              inputProps={{ maxLength: 4000 }}
              fullWidth
            />

            <Divider />

            <Stack
              direction="row"
              spacing={1.5}
              flexWrap="wrap"
              useFlexGap
              justifyContent="space-between"
            >
              <Stack direction="row" spacing={1}>
                <Button
                  variant="contained"
                  onClick={() => void handleSave()}
                  disabled={saving}
                >
                  Save Changes
                </Button>
                {issue.status === "DRAFT" && (
                  <Button
                    variant="outlined"
                    color="error"
                    onClick={() => setConfirmAction({ kind: "DELETE" })}
                    disabled={saving}
                  >
                    Delete Draft
                  </Button>
                )}
              </Stack>

              <Stack direction="row" spacing={1}>
                {issue.status === "DRAFT" && (
                  <Button
                    variant="contained"
                    color="secondary"
                    onClick={() => setConfirmAction({ kind: "PUBLISH" })}
                    disabled={saving}
                  >
                    Publish to Open
                  </Button>
                )}
                {issue.status === "OPEN" && (
                  <Button
                    variant="contained"
                    color="warning"
                    onClick={() => void handleTransition("IN_PROGRESS")}
                    disabled={saving}
                  >
                    Start Investigation
                  </Button>
                )}
                {(issue.status === "OPEN" ||
                  issue.status === "IN_PROGRESS") && (
                  <Button
                    variant="contained"
                    color="success"
                    onClick={() => {
                      setResolveError(null);
                      setResolveOpen(true);
                    }}
                    disabled={saving}
                  >
                    Resolve Issue
                  </Button>
                )}
              </Stack>
            </Stack>
          </Stack>
        ) : (
          <Stack spacing={2.5}>
            <Box>
              <Typography
                variant="caption"
                color="text.secondary"
                display="block"
                sx={{ mb: 0.5 }}
              >
                Description
              </Typography>
              <Typography variant="body1" sx={{ whiteSpace: "pre-wrap" }}>
                {issue.description}
              </Typography>
            </Box>
            {issue.resolutionNotes && (
              <Box>
                <Typography
                  variant="caption"
                  color="text.secondary"
                  display="block"
                  sx={{ mb: 0.5 }}
                >
                  Resolution Notes
                </Typography>
                <Typography variant="body1" sx={{ whiteSpace: "pre-wrap" }}>
                  {issue.resolutionNotes}
                </Typography>
              </Box>
            )}
            {issue.status === "RESOLVED" && (
              <Alert severity="info">
                This issue is resolved and locked as a read-only historical
                record.
              </Alert>
            )}
          </Stack>
        )}
      </Paper>

      <DetailTabs
        ariaLabel="Issue sections"
        tabs={[
          ...(issue.status !== "DRAFT"
            ? [
                {
                  value: "links",
                  label: `Linked tasks (${linkedTasks.length})`,
                  content: (
                    <LinkedRecordsList
                      embedded
                      title="Linked tasks"
                      records={linkedTasks}
                      basePath="/tasks"
                      emptyText="No tasks are linked to this issue."
                      busy={saving}
                      actions={
                        canLink ? (
                          <Button
                            size="small"
                            variant="outlined"
                            onClick={() => void openLinkDialog()}
                          >
                            Link task
                          </Button>
                        ) : undefined
                      }
                      canUnlink={(record) =>
                        canLink && record.status !== "COMPLETED"
                      }
                      onUnlink={(record) => setUnlinkTarget(record)}
                    />
                  ),
                },
                {
                  value: "comments",
                  label: `Comments (${commentCount})`,
                  content: (
                    <CommentsPanel
                      parent="issues"
                      parentId={issue.id}
                      refreshKey={issue.version}
                      canComment={
                        user?.role !== "ADMIN" && issue.status !== "RESOLVED"
                      }
                      closedText={
                        issue.status === "RESOLVED"
                          ? "Resolved issues accept no new comments."
                          : undefined
                      }
                      onCountChange={setCommentCount}
                    />
                  ),
                },
              ]
            : []),
          {
            value: "history",
            label: "History",
            content: (active: boolean) => (
              <HistoryPanel
                parent="issues"
                parentId={issue.id}
                refreshKey={issue.version}
                active={active}
              />
            ),
          },
        ]}
      />

      <LinkRecordDialog
        open={linkOpen}
        target="task"
        candidates={taskCandidates}
        categories={categories}
        intro="Linked To Do and In Progress tasks are Blocked until this issue is resolved or unlinked."
        onClose={() => setLinkOpen(false)}
        onSubmit={handleLink}
      />

      <Dialog
        open={Boolean(unlinkTarget)}
        onClose={() => setUnlinkTarget(null)}
        maxWidth="xs"
        fullWidth
      >
        <DialogTitle>Unlink Task</DialogTitle>
        <DialogContent>
          <DialogContentText>
            Remove the link to &ldquo;{unlinkTarget?.title}&rdquo;? If no other
            open issue is linked, a Blocked task moves back to In Progress.
          </DialogContentText>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setUnlinkTarget(null)}>Cancel</Button>
          <Button
            variant="contained"
            color="error"
            onClick={() => {
              const record = unlinkTarget;
              setUnlinkTarget(null);
              if (record) void handleUnlink(record);
            }}
          >
            Unlink
          </Button>
        </DialogActions>
      </Dialog>

      <Dialog
        open={Boolean(confirmAction)}
        onClose={() => !saving && setConfirmAction(null)}
        maxWidth="xs"
        fullWidth
      >
        <DialogTitle>
          {confirmAction?.kind === "DELETE"
            ? "Delete Draft Issue"
            : "Publish to Open"}
        </DialogTitle>
        <DialogContent>
          <DialogContentText>
            {confirmAction?.kind === "DELETE"
              ? "Are you sure you want to permanently delete this draft issue?"
              : "Publishing this issue makes it visible to your Manager and Admin and it can no longer be deleted. Continue?"}
          </DialogContentText>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setConfirmAction(null)} disabled={saving}>
            Cancel
          </Button>
          <Button
            variant="contained"
            color={confirmAction?.kind === "DELETE" ? "error" : "primary"}
            disabled={saving}
            onClick={() => {
              const action = confirmAction;
              setConfirmAction(null);
              if (!action) return;
              if (action.kind === "DELETE") {
                void handleDelete();
              } else {
                void handleTransition("OPEN");
              }
            }}
          >
            Confirm
          </Button>
        </DialogActions>
      </Dialog>

      <Dialog
        open={resolveOpen}
        onClose={() => !saving && setResolveOpen(false)}
        maxWidth="sm"
        fullWidth
      >
        <DialogTitle>Resolve Issue</DialogTitle>
        <DialogContent>
          <DialogContentText sx={{ mb: 2 }}>
            Resolved issues are locked and cannot be edited afterward. Please
            provide resolution notes explaining how this issue was resolved.
          </DialogContentText>
          {resolveError && (
            <Alert severity="error" sx={{ mb: 2 }}>
              {resolveError}
            </Alert>
          )}
          <TextField
            label="Resolution Notes"
            value={resolveNotes}
            onChange={(e) => {
              setResolveNotes(e.target.value);
              if (resolveError) setResolveError(null);
            }}
            multiline
            minRows={4}
            inputProps={{ maxLength: 4000 }}
            required
            fullWidth
          />
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setResolveOpen(false)} disabled={saving}>
            Cancel
          </Button>
          <Button
            variant="contained"
            color="success"
            disabled={saving}
            onClick={() => void handleConfirmResolve()}
          >
            Confirm Resolve
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
