import React from 'react'
import ReactDOM from 'react-dom/client'
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom'
import App from './App'
import './i18n'
import './index.css'

const defaultLang = localStorage.getItem('lang') || 'de'

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <BrowserRouter>
      <Routes>
        <Route path="/" element={<Navigate to={`/${defaultLang}`} replace />} />
        <Route path="/:lang/*" element={<App />} />
        <Route path="*" element={<Navigate to={`/${defaultLang}`} replace />} />
      </Routes>
    </BrowserRouter>
  </React.StrictMode>,
)
