import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { apiClient } from './api/client'
import App from './App'
import './index.css'

async function bootstrap() {
  // Dev-only sample data (`npm run dev:demo`). This is false in production
  // builds, so this import is dropped from the bundle. The condition is inlined
  // (not imported) so the bundler can statically remove it.
  if (import.meta.env.DEV && import.meta.env.MODE === 'demo') {
    const { installDemoAdapter } = await import('./dev/demoAdapter')
    installDemoAdapter(apiClient)
  }

  createRoot(document.getElementById('root')!).render(
    <StrictMode>
      <App />
    </StrictMode>,
  )
}

void bootstrap()
