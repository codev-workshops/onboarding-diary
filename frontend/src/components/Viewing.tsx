import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { api } from '../api/client'
import type { User } from '../api/types'
import { useAuth } from '../auth/AuthContext'

const KEY = 'od.viewingRecruit'

interface ViewingState {
  /** Recruits the current Manager/Admin may view (empty for Recruits). */
  recruits: User[]
  /** Recruit whose diary is shown. For Recruits this is always themselves. */
  recruitId: number | null
  setRecruitId: (id: number) => void
  /** True when the viewer cannot edit (Manager/Admin). */
  readOnly: boolean
  loading: boolean
}

const ViewingContext = createContext<ViewingState>({ recruits: [], recruitId: null, setRecruitId: () => {}, readOnly: false, loading: false })

export function ViewingProvider({ children }: { children: ReactNode }) {
  const { user } = useAuth()
  const isReviewer = !!user && user.role !== 'Recruit'
  const [recruits, setRecruits] = useState<User[]>([])
  const [selected, setSelected] = useState<number | null>(() => Number(localStorage.getItem(KEY)) || null)
  const [loadedFor, setLoadedFor] = useState<number | null>(null)
  const loading = isReviewer && loadedFor !== user?.id

  useEffect(() => {
    if (!isReviewer) return
    const userId = user?.id ?? null
    api<User[]>('/users?role=Recruit')
      .then(setRecruits)
      .catch(() => setRecruits([]))
      .finally(() => setLoadedFor(userId))
  }, [isReviewer, user?.id])

  const setRecruitId = (id: number) => {
    localStorage.setItem(KEY, String(id))
    setSelected(id)
  }

  const recruitId = !user
    ? null
    : !isReviewer
      ? user.id
      : recruits.some((r) => r.id === selected)
        ? selected
        : (recruits[0]?.id ?? null)

  return (
    <ViewingContext.Provider value={{ recruits, recruitId, setRecruitId, readOnly: isReviewer, loading }}>{children}</ViewingContext.Provider>
  )
}

// eslint-disable-next-line react/only-export-components -- hook colocated with its provider
export const useViewing = () => useContext(ViewingContext)
