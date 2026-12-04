import { Autocomplete, Chip, TextField } from '@mui/material';
import { useEffect, useState } from 'react';
import { MAX_TAGS, MAX_TAG_LENGTH, normalizeTagList, suggestTags } from '../api/tagsApi';

interface TagEditorProps {
  value: string[];
  onChange: (tags: string[]) => void;
  disabled?: boolean;
  label?: string;
  helperText?: string;
  error?: boolean;
  enableSuggestions?: boolean;
}

export function TagEditor({
  value,
  onChange,
  disabled = false,
  label = 'Tags',
  helperText,
  error = false,
  enableSuggestions = true,
}: TagEditorProps) {
  const [inputValue, setInputValue] = useState('');
  const [options, setOptions] = useState<string[]>([]);
  const [localError, setLocalError] = useState<string | null>(null);

  useEffect(() => {
    if (!enableSuggestions || disabled) {
      setOptions([]);
      return;
    }
    let cancelled = false;
    const timer = window.setTimeout(() => {
      suggestTags(inputValue)
        .then((res) => {
          if (!cancelled) setOptions(res);
        })
        .catch(() => {
          if (!cancelled) setOptions([]);
        });
    }, 150);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [inputValue, enableSuggestions, disabled]);

  const commitTags = (nextRaw: string[]) => {
    const normalized = normalizeTagList(nextRaw);
    if (normalized.some((t) => t.length > MAX_TAG_LENGTH)) {
      setLocalError(`Each tag must be at most ${MAX_TAG_LENGTH} characters.`);
      return;
    }
    if (normalized.length > MAX_TAGS) {
      setLocalError(`At most ${MAX_TAGS} unique tags are allowed.`);
      return;
    }
    setLocalError(null);
    onChange(normalized);
  };

  return (
    <Autocomplete
      multiple
      freeSolo
      disabled={disabled}
      options={options.filter((opt) => !value.includes(opt))}
      value={value}
      inputValue={inputValue}
      onInputChange={(_, nextInput, reason) => {
        if (reason === 'input' && nextInput.includes(',')) {
          const parts = nextInput.split(',');
          const trailing = parts.pop() ?? '';
          commitTags([...value, ...parts]);
          setInputValue(trailing);
          return;
        }
        setInputValue(nextInput);
      }}
      onChange={(_, nextVal) => {
        commitTags(nextVal.map(String));
        setInputValue('');
      }}
      onBlur={() => {
        if (inputValue.trim()) {
          commitTags([...value, inputValue]);
          setInputValue('');
        }
      }}
      renderTags={(tagValues, getTagProps) =>
        tagValues.map((option, index) => {
          const { key, ...chipProps } = getTagProps({ index });
          return <Chip key={key} label={option} size="small" {...chipProps} />;
        })
      }
      renderInput={(params) => (
        <TextField
          {...params}
          label={label}
          placeholder={disabled ? undefined : 'Type a tag and press Enter'}
          error={error || Boolean(localError)}
          helperText={localError ?? helperText ?? `Up to ${MAX_TAGS} tags, lowercase, max ${MAX_TAG_LENGTH} chars each.`}
        />
      )}
    />
  );
}
