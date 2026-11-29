import { NavLink } from 'react-router-dom'

/** Moves between the two halves of the health area. `end` stops "Documents" from also lighting up on /health/facts. */
export function HealthTabs() {
  return (
    <nav className="tabs" aria-label="Health data sections">
      <NavLink to="/health" end>
        Documents
      </NavLink>
      <NavLink to="/health/facts">Facts to review</NavLink>
    </nav>
  )
}
