import { useCallback, useEffect, useState } from 'react';
import {
  Alert,
  Box,
  Button,
  Chip,
  CircularProgress,
  Paper,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Typography,
} from '@mui/material';
import { extractErrorMessage } from '../../api/client';
import type { PageResponse } from '../../api/types';
import {
  acknowledgeAllNotifications,
  acknowledgeNotification,
  deleteNotification,
  listNotifications,
  notifyNotificationsChanged,
  type AdminNotification,
  type AdminNotificationType,
} from '../../api/notificationsApi';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { TablePaginationBar } from '../../components/TablePaginationBar';

type View = 'UNACKNOWLEDGED' | 'ALL';

const TYPE_LABELS: Record<AdminNotificationType, { label: string; color: 'error' | 'warning' }> = {
  SMTP_CONNECTIVITY_FAILURE: { label: 'SMTP connectivity', color: 'error' },
  EMAIL_DELIVERY_FAILURE: { label: 'Email delivery', color: 'warning' },
};

export function formatTimestamp(iso: string): string {
  return new Date(iso).toLocaleString(undefined, {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}

export function NotificationsPage() {
  const [view, setView] = useState<View>('UNACKNOWLEDGED');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [data, setData] = useState<PageResponse<AdminNotification> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [ackAllBusy, setAckAllBusy] = useState(false);
  const [deleting, setDeleting] = useState<AdminNotification | null>(null);
  const [deleteBusy, setDeleteBusy] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const result = await listNotifications({
        acknowledged: view === 'UNACKNOWLEDGED' ? false : undefined,
        page,
        size,
      });
      if (result.content.length === 0 && result.totalElements > 0 && page > 0) {
        setPage(Math.max(0, result.totalPages - 1));
        return;
      }
      setData(result);
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load notifications.'));
    } finally {
      setLoading(false);
    }
  }, [view, page, size]);

  useEffect(() => {
    void load();
  }, [load]);

  const afterChange = async () => {
    notifyNotificationsChanged();
    await load();
  };

  const handleAcknowledge = async (n: AdminNotification) => {
    setError(null);
    setBusyId(n.id);
    try {
      await acknowledgeNotification(n.id);
      await afterChange();
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to acknowledge notification.'));
    } finally {
      setBusyId(null);
    }
  };

  const handleAcknowledgeAll = async () => {
    setError(null);
    setAckAllBusy(true);
    try {
      await acknowledgeAllNotifications();
      await afterChange();
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to acknowledge notifications.'));
    } finally {
      setAckAllBusy(false);
    }
  };

  const handleConfirmDelete = async () => {
    if (!deleting) return;
    setError(null);
    setDeleteBusy(true);
    try {
      await deleteNotification(deleting.id);
      setDeleting(null);
      await afterChange();
    } catch (err) {
      setDeleting(null);
      setError(extractErrorMessage(err, 'Failed to delete notification.'));
    } finally {
      setDeleteBusy(false);
    }
  };

  const changeView = (next: View) => {
    setView(next);
    setPage(0);
  };

  const rows = data?.content ?? [];
  const hasUnacknowledged = view === 'UNACKNOWLEDGED' ? (data?.totalElements ?? 0) > 0 : rows.some((r) => !r.acknowledgedAt);

  return (
    <Stack spacing={2.5}>
      <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 2, flexWrap: 'wrap' }}>
        <Box>
          <Typography variant="h4">Notifications</Typography>
          <Typography variant="body2" color="text.secondary">
            System problems that need an Admin, such as email delivery and mail server failures.
          </Typography>
        </Box>
        <Button
          variant="outlined"
          onClick={() => void handleAcknowledgeAll()}
          disabled={ackAllBusy || !hasUnacknowledged}
        >
          Acknowledge all
        </Button>
      </Box>

      {error && <Alert severity="error">{error}</Alert>}

      <Box sx={{ display: 'inline-flex', gap: 0.75 }} role="group" aria-label="Notification filter">
        {(['UNACKNOWLEDGED', 'ALL'] as View[]).map((v) => (
          <Button
            key={v}
            size="small"
            variant={view === v ? 'contained' : 'outlined'}
            color={view === v ? 'primary' : 'inherit'}
            aria-pressed={view === v}
            onClick={() => changeView(v)}
            sx={{ minWidth: 'auto', px: 1.25, py: 0.25, fontSize: '0.75rem', borderRadius: 4 }}
          >
            {v === 'UNACKNOWLEDGED' ? 'Unacknowledged' : 'All'}
          </Button>
        ))}
      </Box>

      <Paper>
        <TableContainer>
          <Table size="small" aria-label="Notifications">
            <TableHead>
              <TableRow>
                <TableCell sx={{ whiteSpace: 'nowrap' }}>Time</TableCell>
                <TableCell>Type</TableCell>
                <TableCell>Description</TableCell>
                <TableCell>Acknowledged</TableCell>
                <TableCell align="right">Actions</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {loading && !data ? (
                <TableRow>
                  <TableCell colSpan={5} align="center" sx={{ py: 4 }}>
                    <CircularProgress size={24} aria-label="Loading notifications" />
                  </TableCell>
                </TableRow>
              ) : rows.length === 0 ? (
                <TableRow>
                  <TableCell colSpan={5} align="center" sx={{ py: 4 }}>
                    <Typography variant="body2" color="text.secondary">
                      {view === 'UNACKNOWLEDGED' ? 'No unacknowledged notifications.' : 'No notifications.'}
                    </Typography>
                  </TableCell>
                </TableRow>
              ) : (
                rows.map((n) => {
                  const type = TYPE_LABELS[n.type] ?? { label: n.type, color: 'warning' as const };
                  return (
                    <TableRow key={n.id} hover>
                      <TableCell sx={{ whiteSpace: 'nowrap' }}>{formatTimestamp(n.createdAt)}</TableCell>
                      <TableCell>
                        <Chip size="small" label={type.label} color={type.color} variant="outlined" />
                      </TableCell>
                      <TableCell sx={{ wordBreak: 'break-word' }}>{n.description}</TableCell>
                      <TableCell>
                        {n.acknowledgedAt ? (
                          <Typography variant="caption" color="text.secondary">
                            {n.acknowledgedByName ? `By ${n.acknowledgedByName}, ` : ''}
                            {formatTimestamp(n.acknowledgedAt)}
                          </Typography>
                        ) : (
                          <Chip size="small" label="New" color="info" />
                        )}
                      </TableCell>
                      <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                        {!n.acknowledgedAt && (
                          <Button
                            size="small"
                            onClick={() => void handleAcknowledge(n)}
                            disabled={busyId === n.id}
                          >
                            Acknowledge
                          </Button>
                        )}
                        <Button size="small" color="error" onClick={() => setDeleting(n)}>
                          Delete
                        </Button>
                      </TableCell>
                    </TableRow>
                  );
                })
              )}
            </TableBody>
          </Table>
        </TableContainer>
        {data && (
          <TablePaginationBar
            page={data.page}
            size={size}
            totalElements={data.totalElements}
            totalPages={data.totalPages}
            onPageChange={setPage}
            onSizeChange={(next) => {
              setSize(next);
              setPage(0);
            }}
          />
        )}
      </Paper>

      <ConfirmDialog
        open={deleting !== null}
        title="Delete notification?"
        message="This permanently removes the notification. To keep it but clear it from the counts, acknowledge it instead."
        confirmLabel="Delete"
        confirmColor="error"
        isSubmitting={deleteBusy}
        onCancel={() => setDeleting(null)}
        onConfirm={() => void handleConfirmDelete()}
      />
    </Stack>
  );
}
