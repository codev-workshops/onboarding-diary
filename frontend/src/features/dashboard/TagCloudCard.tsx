import { Link as RouterLink } from 'react-router-dom';
import { Box, Chip, Paper, Tooltip, Typography } from '@mui/material';
import type { TagCount } from '../../api/dashboardApi';

const STEP_SIZES = ['0.78rem', '0.90rem', '1.04rem', '1.18rem', '1.34rem'] as const;

export function tagStepIndex(count: number, min: number, max: number): number {
  if (max <= min) return 2;
  const ratio = (count - min) / (max - min);
  return Math.min(4, Math.max(0, Math.round(ratio * 4)));
}

interface TagCloudCardProps {
  tags: TagCount[];
  recruitId?: string;
  departmentId?: string;
}

export function TagCloudCard({ tags, recruitId, departmentId }: TagCloudCardProps) {
  const sorted = [...tags].sort((a, b) => a.tag.localeCompare(b.tag));
  const counts = sorted.map((t) => t.count);
  const minCount = counts.length > 0 ? Math.min(...counts) : 0;
  const maxCount = counts.length > 0 ? Math.max(...counts) : 0;

  const buildTagLink = (tag: string) => {
    const params = new URLSearchParams();
    params.set('tags', tag);
    if (recruitId) params.set('recruit_id', recruitId);
    if (departmentId) params.set('department_id', departmentId);
    return `/search?${params.toString()}`;
  };

  return (
    <Paper variant="outlined" sx={{ p: 2 }} component="section" aria-label="Tags">
      <Typography variant="subtitle1" fontWeight={700} gutterBottom>
        Tags
      </Typography>
      {sorted.length === 0 ? (
        <Typography variant="body2" color="text.secondary">
          No tags yet.
        </Typography>
      ) : (
        <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 1, alignItems: 'center' }}>
          {sorted.map(({ tag, count }) => {
            const step = tagStepIndex(count, minCount, maxCount);
            const label = `${tag}, ${count} ${count === 1 ? 'record' : 'records'}`;
            return (
              <Tooltip key={tag} title={`${tag} (${count})`} arrow>
                <Chip
                  component={RouterLink}
                  to={buildTagLink(tag)}
                  clickable
                  label={tag}
                  variant="outlined"
                  aria-label={label}
                  data-tag-step={step}
                  sx={{
                    fontSize: STEP_SIZES[step],
                    fontWeight: step >= 3 ? 600 : 400,
                    height: 'auto',
                    py: 0.35,
                    px: 0.5,
                  }}
                />
              </Tooltip>
            );
          })}
        </Box>
      )}
    </Paper>
  );
}
