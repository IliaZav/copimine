/* Server-side only. Do not bundle COPIMINE_FEED_TOKEN into public JavaScript. */
export type Envelope<T> = { schema: 1; updatedAt: number; data: T };
export type ServerStatus = {
  online: number;
  maxPlayers: number;
  version: string;
  phase: string;
  world: string;
  nether: boolean;
  end: boolean;
  border: number;
};
export type Election = {
  phase: string;
  cycle: number;
  round: number;
  turnout: number;
  president: string;
  termEnd: number;
  candidates: { name: string; program: string; votes: number }[];
};
export type Balance = { name: string; balance: number };

const base = process.env.COPIMINE_API_URL ?? "http://127.0.0.1:25841";
const token = process.env.COPIMINE_FEED_TOKEN;

async function get<T>(path: string): Promise<T> {
  if (!token) throw new Error("COPIMINE_FEED_TOKEN is required on the server");
  const response = await fetch(`${base}${path}`, {
    headers: { Authorization: `Bearer ${token}` },
    cache: "no-store",
  });
  const body = await response.json();
  if (!response.ok) throw new Error(`CopiMine API ${response.status}: ${body.error?.code}`);
  return (body as Envelope<T>).data;
}

export const copimine = {
  status: () => get<ServerStatus>("/api/v1/server/status"),
  election: () => get<Election>("/api/v1/elections/current"),
  leaderboard: () => get<Balance[]>("/api/v1/economy/leaderboard"),
  endRift: () => get<Record<string, unknown>>("/api/v1/events/end-rift"),
};