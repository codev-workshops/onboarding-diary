import type { ReactNode } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import { Box, Button, Link, Paper, Stack, Typography } from '@mui/material';
import type { LinkedRecord } from '../api/tasksApi';
import { StatusChip } from './StatusChip';

interface LinkedRecordsListProps {
  title: string;
  /** Rendered inside a DetailTabs panel: no surrounding card or heading. */
  embedded?: boolean;
  records: LinkedRecord[];
  basePath: '/tasks' | '/issues';
  emptyText: string;
  actions?: ReactNode;
  canUnlink?: (record: LinkedRecord) => boolean;
  onUnlink?: (record: LinkedRecord) => void;
  busy?: boolean;
}

/** Linked issues on a task, or linked tasks on an issue (US-59). */
export function LinkedRecordsList({
  title,
  embedded = false,
  records,
  basePath,
  emptyText,
  actions,
  canUnlink,
  onUnlink,
  busy,
}: LinkedRecordsListProps) {
  const content = (
    <>
      <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1.5 }}>
        {!embedded && (
          <Typography variant="h6" fontWeight={700}>
            {title} ({records.length})
          </Typography>
        )}
        {actions && (
          <Stack direction="row" spacing={1}>
            {actions}
          </Stack>
        )}
      </Stack>
      {records.length === 0 ? (
        <Typography variant="body2" color="text.secondary">
          {emptyText}
        </Typography>
      ) : (
        <Stack component="ul" spacing={1} sx={{ listStyle: 'none', p: 0, m: 0 }}>
          {records.map((record) => (
            <Box
              component="li"
              key={record.id}
              sx={{ display: 'flex', alignItems: 'center', gap: 1.5, flexWrap: 'wrap' }}
            >
              <StatusChip code={record.status} />
              <Link component={RouterLink} to={`${basePath}/${record.id}`} underline="hover" sx={{ flex: 1 }}>
                {record.title}
              </Link>
              <Typography variant="caption" color="text.secondary">
                {record.entryDate}
              </Typography>
              {onUnlink && canUnlink?.(record) && (
                <Button size="small" color="error" onClick={() => onUnlink(record)} disabled={busy}>
                  Unlink
                </Button>
              )}
            </Box>
          ))}
        </Stack>
      )}
    </>
  );
  return embedded ? content : <Paper sx={{ p: 3, mt: 2 }}>{content}</Paper>;
}
