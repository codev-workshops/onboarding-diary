import { useEffect, useState } from 'react';
import { Autocomplete, TextField } from '@mui/material';
import { listRecruits, type RecruitOption } from '../api/adminApi';

interface RecruitAutocompleteProps {
  value: RecruitOption | null;
  onChange: (value: RecruitOption | null) => void;
  departmentId?: string;
  label?: string;
  size?: 'small' | 'medium';
  minWidth?: number;
  onInputChange?: (input: string) => void;
  /** Only recruits the current Manager can assign tasks to (active, currently assigned). */
  assignableOnly?: boolean;
  /** Only recruits currently assigned to the current Manager (active or disabled, excluding former reports). */
  currentOnly?: boolean;
}

export function RecruitAutocomplete({
  value,
  onChange,
  departmentId,
  label = 'Recruit',
  size = 'small',
  minWidth = 230,
  onInputChange,
  assignableOnly = false,
  currentOnly = false,
}: RecruitAutocompleteProps) {
  const [options, setOptions] = useState<RecruitOption[]>([]);
  const [inputValue, setInputValue] = useState('');
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    let active = true;
    setLoading(true);
    listRecruits({
      q: inputValue.trim() || undefined,
      department_id: departmentId || undefined,
      ...(assignableOnly ? { assignable: true } : {}),
      ...(currentOnly ? { current_only: true } : {}),
    })
      .then((res) => {
        if (active) setOptions(res);
      })
      .catch(() => {
        if (active) setOptions([]);
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [inputValue, departmentId, assignableOnly, currentOnly]);

  return (
    <Autocomplete
      size={size}
      sx={{ minWidth }}
      options={options}
      value={value}
      loading={loading}
      onChange={(_e, next) => onChange(next)}
      inputValue={inputValue}
      onInputChange={(_e, nextInput) => {
        setInputValue(nextInput);
        onInputChange?.(nextInput);
      }}
      isOptionEqualToValue={(opt, val) => opt.id === val.id}
      getOptionLabel={(opt) => `${opt.name} (${opt.email})`}
      renderInput={(params) => (
        <TextField {...params} label={label} placeholder="Search name or email" />
      )}
    />
  );
}
