// The site's sky follows the visitor's local time: dawn, day, dusk or night.
// It only tints the home sky within the chosen light or dark theme.
export function daypartFor(hour) {
  if (hour >= 5 && hour < 8) return 'dawn'
  if (hour >= 8 && hour < 18) return 'day'
  if (hour >= 18 && hour < 21) return 'dusk'
  return 'night'
}

export function trackDaypart(root = document.documentElement, now = () => new Date()) {
  const apply = () => {
    root.dataset.daypart = daypartFor(now().getHours())
  }
  apply()
  // Checking every ten minutes is enough to follow sunset without busy work.
  const timer = setInterval(apply, 10 * 60 * 1000)
  return () => clearInterval(timer)
}
