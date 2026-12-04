import { Autocomplete, Box, Chip, TextField, ToggleButton, ToggleButtonGroup } from '@mui/material';
import { useState } from 'react';
import { normalizeTagList, type TagMatchMode } from '../api/tagsApi';

interface TagFilterProps {
  tags: string[];
  matchMode: TagMatchMode;
  onTagsChange: (tags: string[]) => void;
  onMatchModeChange: (mode: TagMatchMode) => void;
  size?: 'small' | 'medium';
}

export function TagFilter({
  tags,
  matchMode,
  onTagsChange,
  onMatchModeChange,
  size = 'small',
}: TagFilterProps) {
  const [inputValue, setInputValue] = useState('');

  const commit = (nextRaw: string[]) => {
    onTagsChange(normalizeTagList(nextRaw));
  };

  return (
    <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, flexWrap: 'wrap' }}>
      <Autocomplete
        multiple
        freeSolo
        size={size}
        options={[]}
        value={tags}
        inputValue={inputValue}
        onInputChange={(_, nextInput, reason) => {
          if (reason === 'input' && nextInput.includes(',')) {
            const parts = nextInput.split(',');
            const trailing = parts.pop() ?? '';
            commit([...tags, ...parts]);
            setInputValue(trailing);
            return;
          }
          setInputValue(nextInput);
        }}
        onChange={(_, nextVal) => {
          commit(nextVal.map(String));
          setInputValue('');
        }}
        onBlur={() => {
          if (inputValue.trim()) {
            commit([...tags, inputValue]);
            setInputValue('');
          }
        }}
        renderTags={(tagValues, getTagProps) =>
          tagValues.map((option, index) => {
            const { key, ...chipProps } = getTagProps({ index });
            return <Chip key={key} label={option} size="small" {...chipProps} />;
          })
        }
        sx={{ minWidth: 220 }}
        renderInput={(params) => (
          <TextField {...params} label="Tags" placeholder="Filter tags…" size={size} />
        )}
      />
      {tags.length > 1 && (
        <ToggleButtonGroup
          size="small"
          exclusive
          value={matchMode}
          onChange={(_, next: TagMatchMode | null) => {
            if (next) onMatchModeChange(next);
          }}
          aria-label="Tag match mode"
        >
          <ToggleButton value="ANY">Any</ToggleButton>
          <ToggleButton value="ALL">All</ToggleButton>
        </ToggleButtonGroup>
      )}
    </Box>
  );
}
