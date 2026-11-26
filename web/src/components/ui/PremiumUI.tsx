import React from 'react';
import type { NeonAccent } from '@/theme/designSystem';

interface GlassCardProps extends React.HTMLAttributes<HTMLDivElement> {
  neon?: NeonAccent;
  children: React.ReactNode;
}

export const GlassCard: React.FC<GlassCardProps> = ({
  neon = 'none',
  className = '',
  children,
  ...rest
}) => {
  const neonClass =
    neon === 'purple'
      ? 'glass-card--neon-purple'
      : neon === 'blue'
      ? 'glass-card--neon-blue'
      : '';

  return (
    <div className={`glass-card ${neonClass} ${className}`.trim()} {...rest}>
      {children}
    </div>
  );
};

interface GradientButtonProps
  extends React.ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: 'primary' | 'ghost';
  icon?: React.ReactNode;
  children: React.ReactNode;
}

export const GradientButton: React.FC<GradientButtonProps> = ({
  variant = 'primary',
  icon,
  className = '',
  children,
  type = 'button',
  ...rest
}) => {
  const variantClass = variant === 'ghost' ? 'gradient-btn--ghost' : '';
  return (
    <button
      type={type}
      className={`gradient-btn ${variantClass} ${className}`.trim()}
      {...rest}
    >
      {icon}
      <span>{children}</span>
    </button>
  );
};

interface NeonBadgeProps {
  tone?: 'purple' | 'blue';
  icon?: React.ReactNode;
  children: React.ReactNode;
}

export const NeonBadge: React.FC<NeonBadgeProps> = ({
  tone = 'purple',
  icon,
  children,
}) => {
  const toneClass = tone === 'blue' ? 'neon-badge--blue' : '';
  return (
    <span className={`neon-badge ${toneClass}`.trim()}>
      {icon}
      <span>{children}</span>
    </span>
  );
};

export const PremiumBackdrop: React.FC<{ children: React.ReactNode }> = ({
  children,
}) => <div className="premium-backdrop">{children}</div>;
