import { useEffect } from 'react'

export const searchMaxLength = 100

// Apply the trimmed search term after typing pauses
export function useDebouncedSearch(input: string, applied: string, apply: (keyword: string) => void) {
  const keyword = input.trim()

  useEffect(() => {
    if (keyword === applied) return
    const timer = window.setTimeout(() => apply(keyword), 250)
    return () => window.clearTimeout(timer)
  }, [keyword, applied, apply])
}
