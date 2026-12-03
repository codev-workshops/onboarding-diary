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
import { AcknowledgeDialog } from "../../components/AcknowledgeDialog";
import { CommentsPanel } from "../../components/CommentsPanel";
import { DetailTabs } from "../../components/DetailTabs";
import { HistoryPanel } from "../../components/HistoryPanel";
import { extractErrorMessage } from "../../api/client";
import type { ApiErrorEnvelope } from "../../api/types";
import {
  acknowledgeFeedback,
  closeFeedback,
  deleteFeedback,
  getFeedback,
  updateFeedback,
  type FeedbackItem,
  type FeedbackType,
} from "../../api/feedbackApi";
import {
  feedbackStatusColor,
  feedbackTypeColor,
  formatFeedbackStatus,
  formatFeedbackType,
} from "./FeedbackPage";

export function FeedbackDetailPage() {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const { user } = useAuth();

  const [item, setItem] = useState<FeedbackItem | null>(null);
  const [commentCount, setCommentCount] = useState(0);
  const [ackOpen, setAckOpen] = useState(false);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [conflict, setConflict] = useState(false);
  const [confirmAction, setConfirmAction] = useState<
    null | { kind: "DELETE" } | { kind: "SUBMIT" } | { kind: "CLOSE" }
  >(null);

  const [entryDate, setEntryDate] = useState("");
  const [subject, setSubject] = useState("");
  const [type, setType] = useState<FeedbackType>("POSITIVE");
  const [details, setDetails] = useState("");

  const loadFeedback = useCallback(async () => {
    if (!id) return;
    setLoading(true);
    setError(null);
    setSuccess(null);
    setConflict(false);
    setConfirmAction(null);
    try {
      const data = await getFeedback(id);
      setItem(data);
      setEntryDate(data.entryDate);
      setSubject(data.subject);
      setType(data.type);
      setDetails(data.details);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    void loadFeedback();
  }, [loadFeedback]);

  const isOwnerRecruit = Boolean(
    item && user && user.role === "RECRUIT" && user.id === item.ownerId,
  );
  const canAcknowledge = Boolean(
    item && user?.role === "MANAGER" && item.status === "SUBMITTED",
  );
  const isEditable = Boolean(
    isOwnerRecruit && item && item.status !== "CLOSED",
  );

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
    if (!item) return;
    if (!entryDate || !subject.trim() || !details.trim()) {
      setError("Entry date, subject, and details are required.");
      return;
    }
    setSaving(true);
    setError(null);
    setSuccess(null);
    setConflict(false);
    try {
      const updated = await updateFeedback(item.id, {
        entryDate,
        subject: subject.trim(),
        type,
        details: details.trim(),
        version: item.version,
      });
      setItem(updated);
      setSuccess("Feedback updated.");
    } catch (err) {
      handleMutationError(err);
    } finally {
      setSaving(false);
    }
  };

  const handleSubmit = async () => {
    if (!item) return;
    if (!entryDate || !subject.trim() || !details.trim()) {
      setError("Entry date, subject, and details are required.");
      return;
    }
    setSaving(true);
    setError(null);
    setSuccess(null);
    setConflict(false);
    try {
      const updated = await updateFeedback(item.id, {
        entryDate,
        subject: subject.trim(),
        type,
        details: details.trim(),
        status: "SUBMITTED",
        version: item.version,
      });
      setItem(updated);
      setSuccess("Feedback submitted.");
    } catch (err) {
      handleMutationError(err);
    } finally {
      setSaving(false);
    }
  };

  const handleClose = async () => {
    if (!item) return;
    const trimmedSubject = subject.trim();
    const trimmedDetails = details.trim();
    const hasUnsavedChanges =
      entryDate !== item.entryDate ||
      trimmedSubject !== item.subject ||
      type !== item.type ||
      trimmedDetails !== item.details;

    if (
      hasUnsavedChanges &&
      (!entryDate || !trimmedSubject || !trimmedDetails)
    ) {
      setError("Entry date, subject, and details are required.");
      return;
    }

    setSaving(true);
    setError(null);
    setSuccess(null);
    setConflict(false);
    try {
      const updated = hasUnsavedChanges
        ? await updateFeedback(item.id, {
            entryDate,
            subject: trimmedSubject,
            type,
            details: trimmedDetails,
            status: "CLOSED",
            version: item.version,
          })
        : await closeFeedback(item.id, item.version);
      setItem(updated);
      setEntryDate(updated.entryDate);
      setSubject(updated.subject);
      setType(updated.type);
      setDetails(updated.details);
      setSuccess("Feedback closed.");
    } catch (err) {
      handleMutationError(err);
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async () => {
    if (!item) return;
    setSaving(true);
    setError(null);
    try {
      await deleteFeedback(item.id);
      navigate("/feedback");
    } catch (err) {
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

  if (!item) {
    return (
      <Box>
        <Alert severity="error" sx={{ mb: 2 }}>
          {error ?? "Feedback entry not found."}
        </Alert>
        <Button component={RouterLink} to="/feedback" variant="outlined">
          Back to Feedback
        </Button>
      </Box>
    );
  }

  return (
    <Box>
      <Breadcrumbs sx={{ mb: 1.5 }}>
        <Link
          component={RouterLink}
          to="/feedback"
          underline="hover"
          color="inherit"
        >
          Feedback
        </Link>
        <Typography color="text.primary">{item.subject}</Typography>
      </Breadcrumbs>

      <Stack
        direction={{ xs: "column", sm: "row" }}
        justifyContent="space-between"
        alignItems={{ xs: "flex-start", sm: "center" }}
        spacing={1}
        sx={{ mb: 2 }}
      >
        <Typography variant="h5" fontWeight={700}>
          {item.subject}
        </Typography>
        <Stack direction="row" spacing={1}>
          <Chip
            label={formatFeedbackType(item.type)}
            color={feedbackTypeColor(item.type)}
            variant="outlined"
          />
          <Chip
            label={formatFeedbackStatus(item.status)}
            color={feedbackStatusColor(item.status)}
          />
          <Chip label={`v${item.version}`} size="small" variant="outlined" />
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
                onClick={() => void loadFeedback()}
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
              {item.ownerName} ({item.ownerEmail})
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
              {item.departmentName ?? "Not stamped yet (Draft)"}
              {item.managerName ? ` — ${item.managerName}` : ""}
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
              {item.entryDate}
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
                label="Type"
                value={type}
                onChange={(e) => setType(e.target.value as FeedbackType)}
                fullWidth
              >
                <MenuItem value="POSITIVE">Positive</MenuItem>
                <MenuItem value="SUGGESTION">Suggestion</MenuItem>
                <MenuItem value="CONCERN">Concern</MenuItem>
              </TextField>
            </Stack>

            <TextField
              label="Subject"
              value={subject}
              onChange={(e) => setSubject(e.target.value)}
              inputProps={{ maxLength: 150 }}
              fullWidth
            />
            <TextField
              label="Details"
              value={details}
              onChange={(e) => setDetails(e.target.value)}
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
                {item.status === "DRAFT" && (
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
                {item.status === "DRAFT" && (
                  <Button
                    variant="contained"
                    color="secondary"
                    onClick={() => setConfirmAction({ kind: "SUBMIT" })}
                    disabled={saving}
                  >
                    Submit Feedback
                  </Button>
                )}
                {item.status === "SUBMITTED" && (
                  <Button
                    variant="contained"
                    color="success"
                    onClick={() => setConfirmAction({ kind: "CLOSE" })}
                    disabled={saving}
                  >
                    Close Feedback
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
                Details
              </Typography>
              <Typography variant="body1" sx={{ whiteSpace: "pre-wrap" }}>
                {item.details}
              </Typography>
            </Box>
            {item.status === "CLOSED" && (
              <Alert severity="info">
                This feedback entry is closed and locked as a read-only
                historical record.
              </Alert>
            )}
          </Stack>
        )}
      </Paper>

      <DetailTabs
        ariaLabel="Feedback sections"
        tabs={[
          ...(item.status !== "DRAFT"
            ? [
                {
                  value: "comments",
                  label: `Comments (${commentCount})`,
                  content: (
                    <CommentsPanel
                      parent="feedback"
                      parentId={item.id}
                      refreshKey={item.version}
                      canComment={
                        user?.role !== "ADMIN" && item.status !== "CLOSED"
                      }
                      closedText={
                        item.status === "CLOSED"
                          ? "Closed feedback accepts no new comments."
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
                parent="feedback"
                parentId={item.id}
                refreshKey={item.version}
                active={active}
              />
            ),
          },
        ]}
      />

      <AcknowledgeDialog
        open={ackOpen}
        recordLabel="feedback"
        onClose={() => setAckOpen(false)}
        onSubmit={async (comment) => {
          const updated = await acknowledgeFeedback(
            item.id,
            item.version,
            comment,
          );
          setItem(updated);
          setAckOpen(false);
          setError(null);
          setSuccess("Feedback acknowledged and closed.");
        }}
      />

      <Dialog
        open={Boolean(confirmAction)}
        onClose={() => !saving && setConfirmAction(null)}
        maxWidth="xs"
        fullWidth
      >
        <DialogTitle>
          {confirmAction?.kind === "DELETE"
            ? "Delete Draft Feedback"
            : confirmAction?.kind === "SUBMIT"
              ? "Submit Feedback"
              : "Close Feedback"}
        </DialogTitle>
        <DialogContent>
          <DialogContentText>
            {confirmAction?.kind === "DELETE"
              ? "Are you sure you want to permanently delete this draft feedback?"
              : confirmAction?.kind === "SUBMIT"
                ? "Submitting this feedback makes it visible to your Manager and Admin and it can no longer be deleted. Continue?"
                : "Closed feedback is locked and cannot be edited afterward. Close this feedback entry?"}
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
              } else if (action.kind === "SUBMIT") {
                void handleSubmit();
              } else {
                void handleClose();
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
