/** Central app configuration. Change the product name here only. */
export const APP_NAME = 'TaskFlow'

/** Base path for API calls. In dev, Vite proxies /api to the backend (see vite.config.ts). */
export const API_BASE_URL: string = import.meta.env.VITE_API_BASE_URL ?? '/api'

/**
 * Demo mode serves clearly labelled sample data from src/dev/ without a backend.
 * It exists only until the real APIs are built (Phases 3–6), is enabled with
 * `npm run dev:demo`, and is compiled out of production builds.
 */
export const DEMO_MODE: boolean = import.meta.env.DEV && import.meta.env.MODE === 'demo'
