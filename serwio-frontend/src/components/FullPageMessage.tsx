import type { ReactNode } from 'react';

export function FullPageMessage({ icon, title, children }: { icon: ReactNode; title: ReactNode; children: ReactNode }) {
  return (
    <main className="fullpage">
      <div className="fullpage-card">
        <span className="empty-icon" aria-hidden>{icon}</span>
        <h1>{title}</h1>
        {children}
      </div>
    </main>
  );
}
