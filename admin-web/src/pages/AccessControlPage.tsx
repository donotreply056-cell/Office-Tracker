import { useMemo, useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Pencil, Plus, ShieldCheck, Trash2, Users } from 'lucide-react'
import {
  Button,
  EmptyState,
  ErrorState,
  Field,
  LoadingState,
  PageHeading,
  Panel,
  PanelTitle,
  StatusBadge,
  TableFrame,
} from '../components/ui'
import { apiRequest } from '../lib/api'
import { inputClassName } from '../lib/format'
import type { AccessRole, AccessUser, PermissionDefinition } from '../lib/types'

interface RoleDraft {
  name: string
  description: string
  permissions: string[]
}

const emptyDraft: RoleDraft = { name: '', description: '', permissions: [] }

export function AccessControlPage() {
  const queryClient = useQueryClient()
  const [editingRole, setEditingRole] = useState<AccessRole | null>(null)
  const [draft, setDraft] = useState<RoleDraft>(emptyDraft)
  const permissions = useQuery({
    queryKey: ['access-control', 'permissions'],
    queryFn: () => apiRequest<PermissionDefinition[]>('/admin/access-control/permissions'),
  })
  const roles = useQuery({
    queryKey: ['access-control', 'roles'],
    queryFn: () => apiRequest<AccessRole[]>('/admin/access-control/roles'),
  })
  const users = useQuery({
    queryKey: ['access-control', 'users'],
    queryFn: () => apiRequest<AccessUser[]>('/admin/access-control/users'),
  })
  const permissionGroups = useMemo(() => {
    const groups = new Map<string, PermissionDefinition[]>()
    for (const permission of permissions.data || []) {
      const group = groups.get(permission.group) || []
      group.push(permission)
      groups.set(permission.group, group)
    }
    return [...groups.entries()]
  }, [permissions.data])
  const saveRole = useMutation({
    mutationFn: (input: { id: string | null; draft: RoleDraft }) =>
      apiRequest<AccessRole>(
        input.id
          ? `/admin/access-control/roles/${encodeURIComponent(input.id)}`
          : '/admin/access-control/roles',
        {
          method: input.id ? 'PUT' : 'POST',
          body: {
            name: input.draft.name.trim(),
            description: input.draft.description.trim(),
            permissions: input.draft.permissions,
          },
        },
      ),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['access-control', 'roles'] }),
        queryClient.invalidateQueries({ queryKey: ['access-control', 'users'] }),
      ])
      setEditingRole(null)
      setDraft(emptyDraft)
    },
  })
  const deleteRole = useMutation({
    mutationFn: (role: AccessRole) =>
      apiRequest<void>(`/admin/access-control/roles/${encodeURIComponent(role.id)}`, {
        method: 'DELETE',
      }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['access-control', 'roles'] }),
  })
  const assignRole = useMutation({
    mutationFn: (input: { user: AccessUser; roleId: string }) =>
      apiRequest<AccessUser>(`/admin/access-control/users/${encodeURIComponent(input.user.id)}/role`, {
        method: 'PUT',
        body: { access_role_id: input.roleId || null },
      }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['access-control', 'users'] })
    },
  })

  function edit(role: AccessRole) {
    setEditingRole(role)
    setDraft({
      name: role.name,
      description: role.description,
      permissions: [...role.permissions],
    })
    saveRole.reset()
  }

  function cancelEdit() {
    setEditingRole(null)
    setDraft(emptyDraft)
    saveRole.reset()
  }

  function submitRole(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    saveRole.mutate({ id: editingRole?.id || null, draft })
  }

  function togglePermission(key: string) {
    setDraft((current) => ({
      ...current,
      permissions: current.permissions.includes(key)
        ? current.permissions.filter((permission) => permission !== key)
        : [...current.permissions, key],
    }))
  }

  function confirmDelete(role: AccessRole) {
    if (role.assigned_users > 0) return
    if (window.confirm(`Delete the ${role.name} role?`)) deleteRole.mutate(role)
  }

  const queryError = permissions.error || roles.error || users.error
  const isLoading = permissions.isLoading || roles.isLoading || users.isLoading

  return (
    <div>
      <PageHeading
        eyebrow="Settings"
        title="Access control"
        description="Create custom roles, choose permissions, and assign roles to administrator accounts."
      />
      <div className="mb-5 flex gap-3 rounded-xl border border-blue-200 bg-blue-50 p-4 text-sm text-blue-950">
        <ShieldCheck size={18} className="mt-0.5 shrink-0" />
        <p>
          Custom roles replace the account’s default permission grants. Employee and manager data
          scope remains enforced by the account’s organization assignment. Super-admin and employee
          accounts cannot be assigned custom roles. Role changes revoke existing sessions.
        </p>
      </div>
      {queryError && <div className="mb-5"><ErrorState message={queryError.message} /></div>}
      {isLoading ? <LoadingState /> : (
        <div className="grid items-start gap-5 xl:grid-cols-[0.8fr_1.2fr]">
          <Panel>
            <PanelTitle
              title={editingRole ? `Edit ${editingRole.name}` : 'Create custom role'}
              description="Grant only the permissions needed for the job."
            />
            <form className="space-y-4 p-5" onSubmit={submitRole}>
              <Field label="Role name">
                <input
                  className={inputClassName()}
                  maxLength={120}
                  required
                  value={draft.name}
                  onChange={(event) => setDraft({ ...draft, name: event.target.value })}
                />
              </Field>
              <Field label="Description">
                <textarea
                  className={`${inputClassName()} min-h-20`}
                  maxLength={500}
                  value={draft.description}
                  onChange={(event) => setDraft({ ...draft, description: event.target.value })}
                />
              </Field>
              <div>
                <div className="mb-2 text-xs font-medium text-slate-600">Permissions</div>
                <div className="max-h-[430px] space-y-4 overflow-y-auto rounded-xl border border-slate-200 p-3">
                  {permissionGroups.map(([group, items]) => (
                    <fieldset key={group}>
                      <legend className="mb-2 text-[10px] font-semibold uppercase tracking-wide text-emerald-800">
                        {group}
                      </legend>
                      <div className="space-y-2">
                        {items.map((permission) => (
                          <label key={permission.key} className="flex gap-2.5 rounded-lg p-2 hover:bg-slate-50">
                            <input
                              checked={draft.permissions.includes(permission.key)}
                              className="mt-0.5 accent-emerald-700"
                              onChange={() => togglePermission(permission.key)}
                              type="checkbox"
                            />
                            <span>
                              <span className="block text-xs font-medium text-slate-800">
                                {permission.label}
                              </span>
                              <span className="mt-0.5 block text-[11px] leading-4 text-slate-500">
                                {permission.description}
                              </span>
                            </span>
                          </label>
                        ))}
                      </div>
                    </fieldset>
                  ))}
                </div>
              </div>
              {saveRole.error && <ErrorState message={saveRole.error.message} />}
              <div className="flex gap-2">
                <Button type="submit" disabled={saveRole.isPending}>
                  <Plus size={14} /> {editingRole ? 'Save role' : 'Create role'}
                </Button>
                {editingRole && (
                  <Button variant="secondary" onClick={cancelEdit}>Cancel</Button>
                )}
              </div>
            </form>
          </Panel>

          <div className="space-y-5">
            <Panel>
              <PanelTitle
                title="Custom roles"
                description={`${roles.data?.length || 0} configurable roles`}
              />
              {!roles.data?.length ? (
                <EmptyState
                  title="No custom roles yet"
                  detail="Create a role to provide a tailored permission set."
                />
              ) : (
                <TableFrame>
                  <table className="w-full min-w-[600px] text-left text-xs">
                    <thead className="bg-slate-50 text-[10px] uppercase text-slate-500">
                      <tr>
                        <th className="px-4 py-3">Role</th>
                        <th className="px-4 py-3">Permissions</th>
                        <th className="px-4 py-3">Assigned users</th>
                        <th className="px-4 py-3">Actions</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {roles.data.map((role) => (
                        <tr key={role.id}>
                          <td className="px-4 py-3.5">
                            <div className="font-medium">{role.name}</div>
                            {role.description && (
                              <div className="mt-1 max-w-xs text-[11px] text-slate-500">
                                {role.description}
                              </div>
                            )}
                          </td>
                          <td className="px-4 py-3.5">{role.permissions.length}</td>
                          <td className="px-4 py-3.5">
                            <span className="inline-flex items-center gap-1.5">
                              <Users size={13} /> {role.assigned_users}
                            </span>
                          </td>
                          <td className="px-4 py-3.5">
                            <div className="flex gap-1">
                              <Button variant="secondary" onClick={() => edit(role)}>
                                <Pencil size={13} /> Edit
                              </Button>
                              <Button
                                variant="danger"
                                disabled={role.assigned_users > 0 || deleteRole.isPending}
                                onClick={() => confirmDelete(role)}
                              >
                                <Trash2 size={13} /> Delete
                              </Button>
                            </div>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </TableFrame>
              )}
              {deleteRole.error && <div className="p-4"><ErrorState message={deleteRole.error.message} /></div>}
            </Panel>

            <Panel>
              <PanelTitle
                title="User assignments"
                description="Assigning or changing a role signs the user out of existing sessions."
              />
              {!users.data?.length ? (
                <EmptyState title="No user accounts available" />
              ) : (
                <TableFrame>
                  <table className="w-full min-w-[620px] text-left text-xs">
                    <thead className="bg-slate-50 text-[10px] uppercase text-slate-500">
                      <tr>
                        <th className="px-4 py-3">Account</th>
                        <th className="px-4 py-3">Base role</th>
                        <th className="px-4 py-3">Custom access role</th>
                        <th className="px-4 py-3">Status</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {users.data.map((account) => {
                        const protectedAccount =
                          account.role === 'SUPER_ADMIN' || account.role === 'EMPLOYEE'
                        return (
                          <tr key={account.id}>
                            <td className="px-4 py-3.5">
                              <div className="font-medium">{account.name}</div>
                              <div className="mt-1 text-[11px] text-slate-500">{account.username}</div>
                            </td>
                            <td className="px-4 py-3.5">
                              {account.role.replaceAll('_', ' ')}
                            </td>
                            <td className="px-4 py-3.5">
                              <select
                                aria-label={`Access role for ${account.username}`}
                                className={inputClassName()}
                                disabled={protectedAccount || assignRole.isPending}
                                value={account.access_role_id || ''}
                                onChange={(event) =>
                                  assignRole.mutate({ user: account, roleId: event.target.value })
                                }
                              >
                                <option value="">Use base role permissions</option>
                                {(roles.data || []).map((role) => (
                                  <option key={role.id} value={role.id}>{role.name}</option>
                                ))}
                              </select>
                              {protectedAccount && (
                                <span className="mt-1 block text-[10px] text-slate-500">
                                  Protected account
                                </span>
                              )}
                            </td>
                            <td className="px-4 py-3.5">
                              <StatusBadge value={account.active ? 'ACTIVE' : 'INACTIVE'} />
                            </td>
                          </tr>
                        )
                      })}
                    </tbody>
                  </table>
                </TableFrame>
              )}
              {assignRole.error && <div className="p-4"><ErrorState message={assignRole.error.message} /></div>}
            </Panel>
          </div>
        </div>
      )}
    </div>
  )
}
