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
  Paper,
  Stack,
  TextField,
  Typography,
} from "@mui/material";
import { useAuth } from "../../auth/AuthContext";
import { AcknowledgeDialog } from "../../components/AcknowledgeDialog";
import { CommentsPanel } from "../../components/CommentsPanel";
import { DetailTabs } from "../../components/DetailTabs";
import { HistoryPanel } from "../../components/HistoryPanel";
import { extractErrorMessage } from "../../api/client";
import type { ApiErrorEnvelope } from "../../api/types";
import {
  acknowledgeNote,
  closeNote,
  deleteNote,
  getNote,
  parseTagsInput,
  shareNote,
  updateNote,
  validateTags,
  type NoteItem,
  type UpdateNotePayload,
} from "../../api/notesApi";
import { formatNoteStatus, noteStatusColor } from "./AdditionalNotesPage";

type ConfirmKind = "DELETE" | "SHARE" | "CLOSE";

export function NoteDetailPage() {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const { user } = useAuth();

  const [note, setNote] = useState<NoteItem | null>(null);
  const [commentCount, setCommentCount] = useState(0);
  const [ackOpen, setAckOpen] = useState(false);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [conflict, setConflict] = useState(false);
  const [confirmAction, setConfirmAction] = useState<ConfirmKind | null>(null);

  const [entryDate, setEntryDate] = useState("");
  const [title, setTitle] = useState("");
  const [content, setContent] = useState("");
  const [tagsInput, setTagsInput] = useState("");

  const syncForm = (data: NoteItem) => {
    setEntryDate(data.entryDate);
    setTitle(data.title);
    setContent(data.content);
    setTagsInput(data.tags.join(", "));
  };

  const loadNote = useCallback(async () => {
    if (!id) return;
    setLoading(true);
    setError(null);
    setSuccess(null);
    setConflict(false);
    setConfirmAction(null);
    try {
      const data = await getNote(id);
      setNote(data);
      syncForm(data);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    void loadNote();
  }, [loadNote]);

  const isOwnerRecruit = Boolean(
    note && user && user.role === "RECRUIT" && user.id === note.ownerId,
  );
  const canAcknowledge = Boolean(
    note && user?.role === "MANAGER" && note.status === "SHARED_WITH_MANAGER",
  );
  const isEditable = Boolean(
    isOwnerRecruit && note && note.status !== "CLOSED",
  );

  const buildPayload = (): UpdateNotePayload | null => {
    if (!note) return null;
    if (!entryDate || !title.trim() || !content.trim()) {
      setError("Entry date, title, and content are required.");
      return null;
    }
    const tags = parseTagsInput(tagsInput);
    const tagError = validateTags(tags);
    if (tagError) {
      setError(tagError);
      return null;
    }
    return {
      entryDate,
      title: title.trim(),
      content: content.trim(),
      tags,
      version: note.version,
    };
  };

  const runMutation = async (
    action: (noteId: string, payload: UpdateNotePayload) => Promise<NoteItem>,
    successMessage: string,
  ) => {
    if (!note) return;
    const payload = buildPayload();
    if (!payload) return;
    setSaving(true);
    setError(null);
    setSuccess(null);
    setConflict(false);
    try {
      const updated = await action(note.id, payload);
      setNote(updated);
      syncForm(updated);
      setSuccess(successMessage);
    } catch (err) {
      if (
        axios.isAxiosError<ApiErrorEnvelope>(err) &&
        err.response?.data?.error?.code === "OPTIMISTIC_LOCK_CONFLICT"
      ) {
        setConflict(true);
      }
      setError(extractErrorMessage(err));
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async () => {
    if (!note) return;
    setSaving(true);
    setError(null);
    try {
      await deleteNote(note.id, note.version);
      navigate("/notes");
    } catch (err) {
      if (
        axios.isAxiosError<ApiErrorEnvelope>(err) &&
        err.response?.data?.error?.code === "OPTIMISTIC_LOCK_CONFLICT"
      ) {
        setConflict(true);
      }
      setError(extractErrorMessage(err));
      setSaving(false);
    }
  };

  if (loading) {
    return (
      <Box sx={{ display: "flex", justifyContent: "center", py: 6 }}>
        <CircularProgress />
      </Box>
    );
  }

  if (!note) {
    return (
      <Box>
        <Alert severity="error" sx={{ mb: 2 }}>
          {error ?? "Note not found."}
        </Alert>
        <Button component={RouterLink} to="/notes" variant="outlined">
          Back to Additional Notes
        </Button>
      </Box>
    );
  }

  const confirmCopy: Record<ConfirmKind, { title: string; message: string }> = {
    DELETE: {
      title: "Delete Private Note",
      message: "Are you sure you want to permanently delete this private note?",
    },
    SHARE: {
      title: "Share with Manager",
      message:
        "Sharing makes this note visible to your Manager and Admin. This cannot be undone and the note can no longer be deleted. Continue?",
    },
    CLOSE: {
      title: "Close Note",
      message:
        "Closed notes are locked and cannot be edited afterward. Close this note?",
    },
  };

  return (
    <Box>
      <Breadcrumbs sx={{ mb: 1.5 }}>
        <Link
          component={RouterLink}
          to="/notes"
          underline="hover"
          color="inherit"
        >
          Additional Notes
        </Link>
        <Typography color="text.primary">{note.title}</Typography>
      </Breadcrumbs>

      <Stack
        direction={{ xs: "column", sm: "row" }}
        justifyContent="space-between"
        alignItems={{ xs: "flex-start", sm: "center" }}
        spacing={1}
        sx={{ mb: 2 }}
      >
        <Typography variant="h5" fontWeight={700}>
          {note.title}
        </Typography>
        <Stack direction="row" spacing={1}>
          <Chip
            label={formatNoteStatus(note.status)}
            color={noteStatusColor(note.status)}
          />
          <Chip label={`v${note.version}`} size="small" variant="outlined" />
          {canAcknowledge && (
            <Button
              size="small"
              variant="contained"
              onClick={() => setAckOpen(true)}
            >
              Acknowledge &amp; close
            </Button>
          )}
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
                onClick={() => void loadNote()}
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
              {note.ownerName} ({note.ownerEmail})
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
              {note.departmentName ?? "Not stamped yet (Private)"}
              {note.managerName ? ` — ${note.managerName}` : ""}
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
              {note.entryDate}
            </Typography>
          </Box>
        </Stack>
      </Paper>

      <Paper variant="outlined" sx={{ p: 3 }}>
        {isEditable ? (
          <Stack spacing={2}>
            <TextField
              type="date"
              label="Entry Date"
              value={entryDate}
              onChange={(e) => setEntryDate(e.target.value)}
              slotProps={{ inputLabel: { shrink: true } }}
              fullWidth
            />
            <TextField
              label="Title"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              inputProps={{ maxLength: 150 }}
              fullWidth
            />
            <TextField
              label="Content"
              value={content}
              onChange={(e) => setContent(e.target.value)}
              multiline
              minRows={6}
              inputProps={{ maxLength: 10000 }}
              fullWidth
            />
            <TextField
              label="Tags (comma separated)"
              value={tagsInput}
              onChange={(e) => setTagsInput(e.target.value)}
              helperText="Up to 20 tags, each up to 30 characters."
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
                  onClick={() => void runMutation(updateNote, "Note updated.")}
                  disabled={saving}
                >
                  Save Changes
                </Button>
                {note.status === "PRIVATE" && (
                  <Button
                    variant="outlined"
                    color="error"
                    onClick={() => setConfirmAction("DELETE")}
                    disabled={saving}
                  >
                    Delete Private Note
                  </Button>
                )}
              </Stack>
              <Stack direction="row" spacing={1}>
                {note.status === "PRIVATE" && (
                  <Button
                    variant="contained"
                    color="secondary"
                    onClick={() => setConfirmAction("SHARE")}
                    disabled={saving}
                  >
                    Share with Manager
                  </Button>
                )}
                {note.status === "SHARED_WITH_MANAGER" && (
                  <Button
                    variant="contained"
                    color="success"
                    onClick={() => setConfirmAction("CLOSE")}
                    disabled={saving}
                  >
                    Close Note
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
                Content
              </Typography>
              <Typography variant="body1" sx={{ whiteSpace: "pre-wrap" }}>
                {note.content}
              </Typography>
            </Box>
            <Box>
              <Typography
                variant="caption"
                color="text.secondary"
                display="block"
                sx={{ mb: 0.5 }}
              >
                Tags
              </Typography>
              {note.tags.length === 0 ? (
                <Typography variant="body2" color="text.secondary">
                  No tags
                </Typography>
              ) : (
                <Stack direction="row" spacing={0.5} flexWrap="wrap" useFlexGap>
                  {note.tags.map((t) => (
                    <Chip key={t} size="small" label={t} variant="outlined" />
                  ))}
                </Stack>
              )}
            </Box>
            {note.status === "CLOSED" && (
              <Alert severity="info">
                This note is closed and locked as a read-only historical record.
              </Alert>
            )}
          </Stack>
        )}
      </Paper>

      <DetailTabs
        ariaLabel="Note sections"
        tabs={[
          ...(note.status !== "PRIVATE"
            ? [
                {
                  value: "comments",
                  label: `Comments (${commentCount})`,
                  content: (
                    <CommentsPanel
                      parent="notes"
                      parentId={note.id}
                      refreshKey={note.version}
                      canComment={
                        user?.role !== "ADMIN" && note.status !== "CLOSED"
                      }
                      closedText={
                        note.status === "CLOSED"
                          ? "Closed notes accept no new comments."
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
                parent="notes"
                parentId={note.id}
                refreshKey={note.version}
                active={active}
              />
            ),
          },
        ]}
      />

      <AcknowledgeDialog
        open={ackOpen}
        recordLabel="note"
        onClose={() => setAckOpen(false)}
        onSubmit={async (comment) => {
          const updated = await acknowledgeNote(note.id, note.version, comment);
          setNote(updated);
          setAckOpen(false);
          setError(null);
          setSuccess("Note acknowledged and closed.");
        }}
      />

      <Dialog
        open={Boolean(confirmAction)}
        onClose={() => !saving && setConfirmAction(null)}
        maxWidth="xs"
        fullWidth
      >
        <DialogTitle>
          {confirmAction ? confirmCopy[confirmAction].title : ""}
        </DialogTitle>
        <DialogContent>
          <DialogContentText>
            {confirmAction ? confirmCopy[confirmAction].message : ""}
          </DialogContentText>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setConfirmAction(null)} disabled={saving}>
            Cancel
          </Button>
          <Button
            variant="contained"
            color={confirmAction === "DELETE" ? "error" : "primary"}
            disabled={saving}
            onClick={() => {
              const action = confirmAction;
              setConfirmAction(null);
              if (action === "DELETE") {
                void handleDelete();
              } else if (action === "SHARE") {
                void runMutation(shareNote, "Note shared with your manager.");
              } else if (action === "CLOSE") {
                void runMutation(closeNote, "Note closed.");
              }
            }}
          >
            Confirm
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
