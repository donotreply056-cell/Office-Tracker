import { useMemo, useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ListTodo, Plus } from 'lucide-react'
import { Button, EmptyState, ErrorState, Field, LoadingState, PageHeading, Panel, PanelTitle, StatusBadge } from '../components/ui'
import { apiRequest } from '../lib/api'
import { inputClassName, localDateString } from '../lib/format'

interface EmployeeOption {
  id: string
  full_name: string
  active: boolean
}

interface DayTask {
  id: string
  employee_id: string
  employee_name: string | null
  title: string
  description: string
  task_date: string
  priority: 'LOW' | 'NORMAL' | 'HIGH' | 'URGENT'
  status: 'ASSIGNED' | 'IN_PROGRESS' | 'COMPLETED' | 'CANCELLED'
}

export function TasksPage() {
  const queryClient = useQueryClient()
  const [taskDate, setTaskDate] = useState(() => localDateString())
  const [employeeId, setEmployeeId] = useState('')
  const [title, setTitle] = useState('')
  const [description, setDescription] = useState('')
  const [priority, setPriority] = useState<DayTask['priority']>('NORMAL')

  const employees = useQuery({
    queryKey: ['tasks', 'employees'],
    queryFn: () => apiRequest<EmployeeOption[]>('/admin/employees'),
  })
  const tasks = useQuery({
    queryKey: ['tasks', 'admin', taskDate, employeeId],
    queryFn: () => {
      const params = new URLSearchParams()
      if (taskDate) params.set('task_date', taskDate)
      if (employeeId) params.set('employee_id', employeeId)
      const suffix = params.toString()
      return apiRequest<DayTask[]>(`/admin/tasks${suffix ? `?${suffix}` : ''}`)
    },
  })
  const activeEmployees = useMemo(
    () => (employees.data || []).filter((employee) => employee.active),
    [employees.data],
  )

  const createTask = useMutation({
    mutationFn: () =>
      apiRequest<DayTask>('/admin/tasks', {
        method: 'POST',
        body: { employee_id: employeeId, task_date: taskDate, title, description, priority },
      }),
    onSuccess: () => {
      setTitle('')
      setDescription('')
      setPriority('NORMAL')
      void queryClient.invalidateQueries({ queryKey: ['tasks', 'admin'] })
    },
  })

  const updateStatus = useMutation({
    mutationFn: ({ id, status }: { id: string; status: DayTask['status'] }) =>
      apiRequest<DayTask>(`/admin/tasks/${id}`, {
        method: 'PATCH',
        body: { status },
      }),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['tasks', 'admin'] }),
  })

  function handleSubmit(event: FormEvent) {
    event.preventDefault()
    if (!employeeId || !title.trim()) return
    createTask.mutate()
  }

  return (
    <div>
      <PageHeading eyebrow="Work planning" title="Employee tasks" description="Assign separate day tasks and track each employee's progress." />
      {tasks.isError && <ErrorState message={tasks.error.message} />}
      <div className="grid gap-5 xl:grid-cols-[380px_1fr]">
        <Panel>
          <PanelTitle title="Assign task" description="Task will appear on the employee dashboard" />
          <form className="space-y-4 p-5" onSubmit={handleSubmit}>
            <Field label="Employee">
              <select className={inputClassName()} value={employeeId} onChange={(event) => setEmployeeId(event.target.value)} required>
                <option value="">Select employee</option>
                {activeEmployees.map((employee) => <option key={employee.id} value={employee.id}>{employee.full_name}</option>)}
              </select>
            </Field>
            <Field label="Task date">
              <input className={inputClassName()} type="date" value={taskDate} onChange={(event) => setTaskDate(event.target.value)} required />
            </Field>
            <Field label="Title">
              <input className={inputClassName()} value={title} onChange={(event) => setTitle(event.target.value)} required />
            </Field>
            <Field label="Description">
              <textarea className={`${inputClassName()} min-h-24`} value={description} onChange={(event) => setDescription(event.target.value)} />
            </Field>
            <Field label="Priority">
              <select className={inputClassName()} value={priority} onChange={(event) => setPriority(event.target.value as DayTask['priority'])}>
                <option value="LOW">Low</option>
                <option value="NORMAL">Normal</option>
                <option value="HIGH">High</option>
                <option value="URGENT">Urgent</option>
              </select>
            </Field>
            {createTask.isError && <div className="text-xs text-rose-700">{createTask.error.message}</div>}
            <Button type="submit" disabled={createTask.isPending || !employeeId || !title.trim()}><Plus size={15} /> Assign task</Button>
          </form>
        </Panel>
        <Panel>
          <PanelTitle title="Assigned tasks" description="Filter by date or employee" action={<ListTodo size={18} className="text-slate-400" />} />
          <div className="grid gap-3 border-b border-slate-100 p-4 md:grid-cols-2">
            <input aria-label="Filter task date" className={inputClassName()} type="date" value={taskDate} onChange={(event) => setTaskDate(event.target.value)} />
            <select aria-label="Filter task employee" className={inputClassName()} value={employeeId} onChange={(event) => setEmployeeId(event.target.value)}>
              <option value="">All employees</option>
              {activeEmployees.map((employee) => <option key={employee.id} value={employee.id}>{employee.full_name}</option>)}
            </select>
          </div>
          {tasks.isLoading ? <LoadingState /> : !tasks.data?.length ? <EmptyState title="No tasks assigned" /> : (
            <div className="divide-y divide-slate-100">
              {tasks.data.map((task) => (
                <div key={task.id} className="p-5">
                  <div className="flex items-start justify-between gap-4">
                    <div>
                      <div className="text-sm font-semibold text-slate-900">{task.title}</div>
                      <div className="mt-1 text-xs text-slate-500">{task.employee_name || 'Employee'} · {task.task_date} · {task.priority}</div>
                      {task.description && <p className="mt-2 text-sm text-slate-600">{task.description}</p>}
                    </div>
                    <StatusBadge value={task.status} />
                  </div>
                  <select
                    aria-label={`Status for ${task.title}`}
                    className="mt-3 rounded-lg border border-slate-200 px-3 py-2 text-xs"
                    value={task.status}
                    onChange={(event) => updateStatus.mutate({ id: task.id, status: event.target.value as DayTask['status'] })}
                  >
                    <option value="ASSIGNED">Assigned</option>
                    <option value="IN_PROGRESS">In progress</option>
                    <option value="COMPLETED">Completed</option>
                    <option value="CANCELLED">Cancelled</option>
                  </select>
                </div>
              ))}
            </div>
          )}
        </Panel>
      </div>
    </div>
  )
}
