import type { PageResponse } from './types';

const PAGE_SIZE = 100;
const MAX_PAGES = 50;

/** Loads every page of a paged list endpoint (bounded), e.g. for pickers that must offer all eligible records. */
export async function fetchAllPages<T>(load: (page: number, size: number) => Promise<PageResponse<T>>): Promise<T[]> {
  const items: T[] = [];
  for (let page = 0; page < MAX_PAGES; page++) {
    const res = await load(page, PAGE_SIZE);
    items.push(...res.content);
    if (res.last || res.content.length === 0) break;
  }
  return items;
}
