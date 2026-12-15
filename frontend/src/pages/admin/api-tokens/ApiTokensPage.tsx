import { useEffect, useState } from 'react';
import { Copy, KeyRound, Loader2 } from 'lucide-react';
import { toast } from 'sonner';

import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { QueryError } from '@/components/QueryError';
import { useConfirm } from '@/components/ConfirmDialog';
import { useHelpContent } from '@/context/HelpContext';
import { ApiTokensHelp } from '@/help/ApiTokensHelp';
import { useAdminApiTokens, useCreateApiToken, useRevokeApiToken } from '@/hooks/admin/useAdminApiTokens';
import type { ApiTokenDto, ApiTokenScope } from '@/lib/adminApi';
import { formatDateTime } from '@/lib/dates';
import { getApiErrorMessage } from '@/lib/errors';

const SCOPES: { id: ApiTokenScope; label: string; hint: string }[] = [
  { id: 'READ', label: 'Read', hint: 'Events, races, results, live timing and championships' },
  { id: 'SCREEN_MESSAGE', label: 'Screen messages', hint: 'Put a message or banner on the display screens' },
  { id: 'AUDIO_ANNOUNCE', label: 'Announcements', hint: 'Have the announcer say a line for a race' },
];

const SCOPE_LABEL = Object.fromEntries(SCOPES.map(s => [s.id, s.label])) as Record<ApiTokenScope, string>;

/** A token's state at a moment, for the list. */
function statusOf(token: ApiTokenDto, now: number): 'revoked' | 'expired' | 'active' {
  if (token.revokedAt) return 'revoked';
  if (token.expiresAt && new Date(token.expiresAt).getTime() <= now) return 'expired';
  return 'active';
}

/**
 * API tokens for outside tools (#750): an admin makes a token with the scopes the tool needs, copies it once, and
 * revokes it when it is no longer wanted. The server keeps only a hash, so a token cannot be shown again. Tokens
 * work only while the integration switch (`rctiming.public-api.enabled`) is on.
 */
export default function ApiTokensPage() {
  useHelpContent(ApiTokensHelp);
  const { data, isLoading, isError, refetch } = useAdminApiTokens();
  const create = useCreateApiToken();
  const revoke = useRevokeApiToken();
  const { confirm, dialog } = useConfirm();

  const [name, setName] = useState('');
  const [scopes, setScopes] = useState<ApiTokenScope[]>(['READ']);
  const [expiry, setExpiry] = useState('');
  // The value is read from the mutation's own result, and cleared with it when the dialog closes or the page leaves
  const made = create.data?.value ?? null;
  const { reset: resetCreate } = create;
  useEffect(() => resetCreate, [resetCreate]);
  // Read when the page opens: the list does not need to flip a token to expired while it is up
  const [now] = useState(() => Date.now());
  const today = new Date(now - new Date(now).getTimezoneOffset() * 60_000).toISOString().slice(0, 10);

  function toggle(scope: ApiTokenScope, on: boolean) {
    setScopes(current => (on ? [...current, scope] : current.filter(s => s !== scope)));
  }

  const canCreate = name.trim().length > 0 && scopes.length > 0 && !create.isPending;

  function onCreate(e: React.FormEvent) {
    e.preventDefault();
    if (!canCreate) return;
    create.mutate(
      { name: name.trim(), scopes, expiresAt: expiry ? new Date(`${expiry}T23:59:59`).toISOString() : null },
      {
        onSuccess: () => {
          setName('');
          setExpiry('');
        },
        onError: err => toast.error(getApiErrorMessage(err, 'Could not make the token.')),
      },
    );
  }

  async function onRevoke(token: ApiTokenDto) {
    const ok = await confirm({
      title: `Revoke ${token.name}?`,
      description: 'The tool using it stops working at once. This cannot be undone; make a new token instead.',
      confirmLabel: 'Revoke',
      destructive: true,
    });
    if (!ok) return;
    revoke.mutate(token.id, {
      onSuccess: () => toast.success(`Revoked ${token.name}`),
      onError: err => toast.error(getApiErrorMessage(err, 'Could not revoke the token.')),
    });
  }

  async function copy(text: string) {
    try {
      await navigator.clipboard.writeText(text);
      toast.success('Copied.');
    } catch {
      toast.error('Could not copy. Select the token and copy it by hand.');
    }
  }


  return (
    <div className="max-w-3xl space-y-6">
      <div>
        <h1 className="text-2xl font-semibold">API tokens</h1>
        <p className="text-sm text-muted-foreground mt-1">
          A token lets an outside tool, such as a club website or a stats program, use the timing system without an
          official&apos;s sign-in. Each token has only the scopes it needs. Tokens work only while the integration
          switch is on (<code className="rounded bg-muted px-1 py-0.5 text-xs">rctiming.public-api.enabled</code>, off
          by default).
        </p>
      </div>

      <form onSubmit={onCreate} className="rounded-lg border p-4 space-y-4" aria-label="Make a token">
        <h2 className="font-semibold">Make a token</h2>
        <div className="space-y-1.5">
          <Label htmlFor="token-name">Name</Label>
          <Input id="token-name" value={name} maxLength={100} placeholder="Club website" onChange={e => setName(e.target.value)} />
        </div>
        <fieldset className="space-y-2">
          <legend className="text-sm font-medium">What it may do</legend>
          {SCOPES.map(scope => (
            <div key={scope.id} className="flex items-start gap-2">
              <Checkbox
                id={`scope-${scope.id}`}
                checked={scopes.includes(scope.id)}
                onCheckedChange={checked => toggle(scope.id, checked === true)}
              />
              <Label htmlFor={`scope-${scope.id}`} className="flex flex-col items-start gap-0.5 font-normal">
                <span className="font-medium">{scope.label}</span>
                <span className="text-xs text-muted-foreground">{scope.hint}</span>
              </Label>
            </div>
          ))}
        </fieldset>
        <div className="space-y-1.5">
          <Label htmlFor="token-expiry">Stops working after (optional, end of that day)</Label>
          <Input id="token-expiry" type="date" min={today} value={expiry} onChange={e => setExpiry(e.target.value)} className="w-48" />
        </div>
        <Button type="submit" disabled={!canCreate}>
          {create.isPending && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />}
          Make token
        </Button>
        {!canCreate && !create.isPending && (
          <p className="text-xs text-muted-foreground">Give it a name and pick at least one scope.</p>
        )}
      </form>

      {isLoading && (
        <div className="flex items-center gap-2 py-8">
          <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
          <span className="text-sm text-muted-foreground">Loading tokens…</span>
        </div>
      )}
      {isError && <QueryError message="Could not load the tokens." onRetry={refetch} />}

      {data && data.length === 0 && (
        <div className="flex flex-col items-center justify-center py-12 text-center">
          <KeyRound className="h-10 w-10 text-muted-foreground mb-4" aria-hidden="true" />
          <h2 className="text-lg font-semibold">No tokens yet</h2>
          <p className="text-sm text-muted-foreground mt-1">Make one above when a tool needs access.</p>
        </div>
      )}

      {data && data.length > 0 && (
        <ul className="divide-y rounded-lg border" aria-label="API tokens">
          {data.map(token => {
            const status = statusOf(token, now);
            return (
              <li key={token.id} className="flex items-center justify-between gap-4 px-4 py-3">
                <div className="min-w-0">
                  <p className="font-medium truncate">
                    {token.name}{' '}
                    {status !== 'active' && (
                      <span className="text-xs font-normal text-destructive">({status})</span>
                    )}
                  </p>
                  <p className="text-xs text-muted-foreground">
                    <code>{token.prefix}…</code> · {token.scopes.map(s => SCOPE_LABEL[s]).join(', ')}
                  </p>
                  <p className="text-xs text-muted-foreground">
                    Made {formatDateTime(token.createdAt)} ·{' '}
                    {token.lastUsedAt ? `last used ${formatDateTime(token.lastUsedAt)}` : 'never used'}
                    {token.expiresAt ? ` · expires ${formatDateTime(token.expiresAt)}` : ''}
                  </p>
                </div>
                {status === 'active' && (
                  <Button size="sm" variant="outline" aria-label={`Revoke ${token.name}`} disabled={revoke.isPending} onClick={() => onRevoke(token)}>
                    Revoke
                  </Button>
                )}
              </li>
            );
          })}
        </ul>
      )}

      <Dialog open={made !== null} onOpenChange={open => { if (!open) resetCreate(); }}>
        {/* Only Done or the close button close it: a stray click outside must not lose the only copy */}
        <DialogContent onInteractOutside={e => e.preventDefault()}>
          <DialogHeader>
            <DialogTitle>Copy the token now</DialogTitle>
            <DialogDescription>
              This is the only time it is shown. The app keeps only a fingerprint, so a lost token is replaced, not
              recovered. Give it only to the tool it is for.
            </DialogDescription>
          </DialogHeader>
          <Label htmlFor="new-token-value">The new token</Label>
          <Input id="new-token-value" readOnly value={made ?? ''} className="font-mono text-xs" onFocus={e => e.currentTarget.select()} />
          <DialogFooter>
            <Button variant="outline" onClick={() => made && copy(made)}>
              <Copy className="h-4 w-4" aria-hidden="true" />
              Copy
            </Button>
            <Button onClick={() => resetCreate()}>Done</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
      {dialog}
    </div>
  );
}
