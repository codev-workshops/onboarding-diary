import { useRef, useState, type FormEvent } from 'react';
import {
  Alert,
  Box,
  Button,
  Card,
  CardContent,
  Checkbox,
  FormControlLabel,
  MenuItem,
  Stack,
  TextField,
  Typography,
} from '@mui/material';
import DownloadIcon from '@mui/icons-material/Download';
import { useAuth } from '../../auth/AuthContext';
import type { RecruitOption } from '../../api/adminApi';
import { downloadReportCsv, type ReportType } from '../../api/reportsApi';
import { extractErrorMessage } from '../../api/client';
import { RecruitAutocomplete } from '../../components/RecruitAutocomplete';

const REPORT_TYPES: { value: ReportType; label: string }[] = [
  { value: 'TASKS', label: 'Tasks' },
  { value: 'ISSUES', label: 'Issues' },
  { value: 'FEEDBACK', label: 'Feedback' },
  { value: 'COMBINED', label: 'Combined' },
];

export function ReportsPage() {
  const { user } = useAuth();
  const isRecruit = user?.role === 'RECRUIT';
  const isManager = user?.role === 'MANAGER';

  const [type, setType] = useState<ReportType>('COMBINED');
  const [dateFrom, setDateFrom] = useState('');
  const [dateTo, setDateTo] = useState('');
  const [recruit, setRecruit] = useState<RecruitOption | null>(null);
  const [recruitInput, setRecruitInput] = useState('');
  const [fromIncomplete, setFromIncomplete] = useState(false);
  const [toIncomplete, setToIncomplete] = useState(false);
  const fromRef = useRef<HTMLInputElement>(null);
  const toRef = useRef<HTMLInputElement>(null);
  const [includeNotes, setIncludeNotes] = useState(false);
  const [includeDrafts, setIncludeDrafts] = useState(false);
  const [downloading, setDownloading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  const dateRangeError =
    fromIncomplete || toIncomplete
      ? 'Enter a complete date or clear the field.'
      : dateFrom && dateTo && dateFrom > dateTo
        ? 'From date cannot be after To date.'
        : null;
  const recruitLabel = recruit ? `${recruit.name} (${recruit.email})` : '';
  const recruitError =
    !isRecruit && recruitInput.trim() && recruitInput !== recruitLabel
      ? 'Select a recruit from the list or clear the field.'
      : null;

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setSuccess(null);
    // Partially typed dates report an empty value without firing onChange, so re-check on submit.
    const partialDate = Boolean(fromRef.current?.validity?.badInput || toRef.current?.validity?.badInput);
    if (partialDate) {
      setFromIncomplete(Boolean(fromRef.current?.validity?.badInput));
      setToIncomplete(Boolean(toRef.current?.validity?.badInput));
    }
    const blocking = partialDate ? 'Enter a complete date or clear the field.' : dateRangeError ?? recruitError;
    if (blocking) {
      setError(blocking);
      return;
    }
    setDownloading(true);
    try {
      await downloadReportCsv({
        type,
        date_from: dateFrom || undefined,
        date_to: dateTo || undefined,
        recruit_id: isRecruit ? undefined : recruit?.id,
        include_notes: type === 'COMBINED' ? includeNotes : undefined,
        include_drafts: isRecruit ? includeDrafts : undefined,
      });
      setSuccess('Report downloaded.');
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to generate report.'));
    } finally {
      setDownloading(false);
    }
  };

  return (
    <Box>
      <Typography variant="h5" component="h1" fontWeight={700} gutterBottom>
        Reports
      </Typography>
      <Card variant="outlined" sx={{ maxWidth: 640 }}>
        <CardContent>
          <Box component="form" onSubmit={handleSubmit} noValidate>
            <Stack spacing={2}>
              <TextField
                select
                size="small"
                label="Report Type"
                value={type}
                onChange={(e) => setType(e.target.value as ReportType)}
              >
                {REPORT_TYPES.map((t) => (
                  <MenuItem key={t.value} value={t.value}>
                    {t.label}
                  </MenuItem>
                ))}
              </TextField>
              <Stack direction="row" spacing={1}>
                <TextField
                  size="small"
                  type="date"
                  label="From"
                  inputRef={fromRef}
                  value={dateFrom}
                  onChange={(e) => {
                    setDateFrom(e.target.value);
                    setFromIncomplete((e.target as HTMLInputElement).validity?.badInput ?? false);
                  }}
                  slotProps={{ inputLabel: { shrink: true } }}
                  error={Boolean(dateRangeError)}
                  sx={{ flex: 1 }}
                />
                <TextField
                  size="small"
                  type="date"
                  label="To"
                  inputRef={toRef}
                  value={dateTo}
                  onChange={(e) => {
                    setDateTo(e.target.value);
                    setToIncomplete((e.target as HTMLInputElement).validity?.badInput ?? false);
                  }}
                  slotProps={{ inputLabel: { shrink: true } }}
                  error={Boolean(dateRangeError)}
                  helperText={dateRangeError ?? ' '}
                  sx={{ flex: 1 }}
                />
              </Stack>
              {isRecruit ? (
                <TextField size="small" label="Recruit" value={user?.name ?? 'Myself'} disabled />
              ) : (
                <Box>
                  <RecruitAutocomplete
                    value={recruit}
                    onChange={setRecruit}
                    onInputChange={setRecruitInput}
                    minWidth={320}
                  />
                  <Typography variant="caption" color={recruitError ? 'error' : 'text.secondary'}>
                    {recruitError ??
                      (isManager ? 'Leave blank for all my recruits.' : 'Leave blank for all recruits.')}
                  </Typography>
                </Box>
              )}
              {type === 'COMBINED' && (
                <FormControlLabel
                  control={<Checkbox checked={includeNotes} onChange={(e) => setIncludeNotes(e.target.checked)} />}
                  label="Include Shared Notes"
                />
              )}
              {isRecruit && (
                <FormControlLabel
                  control={<Checkbox checked={includeDrafts} onChange={(e) => setIncludeDrafts(e.target.checked)} />}
                  label="Include Own Drafts"
                />
              )}
              {error && <Alert severity="error">{error}</Alert>}
              {success && <Alert severity="success">{success}</Alert>}
              <Box>
                <Button
                  type="submit"
                  variant="contained"
                  startIcon={<DownloadIcon />}
                  disabled={downloading || Boolean(dateRangeError) || Boolean(recruitError)}
                >
                  {downloading ? 'Generating…' : 'Download CSV'}
                </Button>
              </Box>
            </Stack>
          </Box>
        </CardContent>
      </Card>
    </Box>
  );
}
