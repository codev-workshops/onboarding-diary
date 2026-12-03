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
}

export function RecruitAutocomplete({
  value,
  onChange,
  departmentId,
  label = 'Recruit',
  size = 'small',
  minWidth = 230,
  onInputChange,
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
  }, [inputValue, departmentId]);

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
