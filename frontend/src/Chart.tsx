import { BarChart, Bar, ResponsiveContainer, Tooltip, XAxis, Cell, ReferenceLine } from 'recharts';
import { money } from './ui';
export default function Chart({ rows }: { rows: { name: string; amount: number }[] }) {
  return (
    <div className="chart">
      <ResponsiveContainer width="100%" height={192}>
        <BarChart data={rows}>
          <XAxis hide />
          <ReferenceLine y={0} stroke="var(--muted)" />
          <Tooltip contentStyle={{ color: '#142e48' }} formatter={(v) => money(Number(v))} />
          <Bar dataKey="amount" isAnimationActive={false} maxBarSize={36} radius={5}>
            {rows.map((r, i) => (
              <Cell key={i} fill={r.amount < 0 ? '#7391bd' : '#0ba98a'} />
            ))}
          </Bar>
        </BarChart>
      </ResponsiveContainer>
      <div className="actions">
        <small>↑ Credits · above zero</small>
        <small>↓ Debits · below zero</small>
      </div>
    </div>
  );
}
