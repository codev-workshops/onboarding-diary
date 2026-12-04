import {
  Box,
  Card,
  CardActionArea,
  CardContent,
  Chip,
  LinearProgress,
  Stack,
  Typography,
} from '@mui/material';
import { useNavigate } from 'react-router-dom';
import type { ChecklistProgressDto } from '../../api/checklistsApi';

interface ChecklistProgressSectionProps {
  items: ChecklistProgressDto[];
  assigneeId?: string;
}

export function ChecklistProgressSection({ items, assigneeId }: ChecklistProgressSectionProps) {
  const navigate = useNavigate();

  if (items.length === 0) {
    return null;
  }

  return (
    <Box sx={{ mt: 3 }}>
      <Typography variant="h6" sx={{ mb: 1.5, fontWeight: 600 }}>
        Onboarding Checklists
      </Typography>
      <Box
        sx={{
          display: 'grid',
          gridTemplateColumns: { xs: '1fr', sm: 'repeat(2, 1fr)', md: 'repeat(3, 1fr)' },
          gap: 2,
        }}
      >
        {items.map((item) => {
          const pct =
            item.totalTasks > 0
              ? Math.round((item.completedTasks / item.totalTasks) * 100)
              : 0;
          const params = new URLSearchParams({ checklist_id: item.checklistId });
          if (assigneeId) params.set('assignee_id', assigneeId);
          return (
            <Card variant="outlined" sx={{ height: '100%' }} key={item.runId}>
              <CardActionArea
                onClick={() => navigate(`/tasks?${params.toString()}`)}
                sx={{ height: '100%', alignItems: 'flex-start' }}
              >
                <CardContent>
                  <Stack direction="row" justifyContent="space-between" alignItems="center" spacing={1}>
                    <Typography variant="subtitle1" fontWeight={600} noWrap>
                      {item.checklistName}
                    </Typography>
                    <Chip
                      size="small"
                      label={`${item.completedTasks}/${item.totalTasks}`}
                      color={pct === 100 && item.totalTasks > 0 ? 'success' : 'primary'}
                      variant="outlined"
                    />
                  </Stack>

                  <LinearProgress
                    variant="determinate"
                    value={pct}
                    sx={{ my: 1.5, height: 8, borderRadius: 4 }}
                    color={pct === 100 && item.totalTasks > 0 ? 'success' : 'primary'}
                  />

                  <Stack direction="row" justifyContent="space-between" flexWrap="wrap" gap={1}>
                    <Typography variant="caption" color="text.secondary">
                      Est: {item.completedEstimateHours.toFixed(1)}/{item.totalEstimateHours.toFixed(1)}h
                    </Typography>
                    <Typography variant="caption" color="text.secondary">
                      Logged: {item.loggedHours.toFixed(1)}h
                    </Typography>
                    {item.overdueTasks > 0 && (
                      <Chip
                        size="small"
                        color="error"
                        label={`${item.overdueTasks} overdue`}
                        sx={{ height: 20, fontSize: '0.7rem' }}
                      />
                    )}
                  </Stack>
                </CardContent>
              </CardActionArea>
            </Card>
          );
        })}
      </Box>
    </Box>
  );
}
