import uuid
from datetime import date

from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.audit import record_audit
from app.db import get_db
from app.dependencies import get_current_user, require_roles
from app.models import DayTask, Employee, Role, User


router = APIRouter(tags=["tasks"])


def _task_response(task: DayTask, employee: Employee | None, db: Session) -> dict:
    assigned_by = db.get(User, task.assigned_by_id)
    return {
        "id": str(task.id),
        "employee_id": str(task.employee_id),
        "employee_name": employee.full_name if employee else None,
        "assigned_by_id": str(task.assigned_by_id),
        "assigned_by_name": assigned_by.username if assigned_by else None,
        "title": task.title,
        "description": task.description,
        "task_date": task.task_date.isoformat(),
        "priority": task.priority,
        "status": task.status,
        "created_at": task.created_at,
        "updated_at": task.updated_at,
    }


@router.get("/admin/tasks")
def list_admin_tasks(
    task_date: date | None = None,
    employee_id: uuid.UUID | None = None,
    user: User = Depends(require_roles(Role.SUPER_ADMIN, Role.HR_ADMIN, Role.MANAGER)),
    db: Session = Depends(get_db),
) -> list[dict]:
    del user
    statement = select(DayTask, Employee).join(Employee, Employee.id == DayTask.employee_id)
    if task_date is not None:
        statement = statement.where(DayTask.task_date == task_date)
    if employee_id is not None:
        statement = statement.where(DayTask.employee_id == employee_id)
    rows = db.execute(statement.order_by(DayTask.task_date.desc(), DayTask.created_at.desc())).all()
    return [_task_response(task, employee, db) for task, employee in rows]


@router.post("/admin/tasks", status_code=status.HTTP_201_CREATED)
def create_admin_task(
    payload: dict,
    user: User = Depends(require_roles(Role.SUPER_ADMIN, Role.HR_ADMIN, Role.MANAGER)),
    db: Session = Depends(get_db),
) -> dict:
    try:
        employee_id = uuid.UUID(str(payload["employee_id"]))
        task_date = date.fromisoformat(str(payload["task_date"]))
    except (KeyError, TypeError, ValueError):
        raise HTTPException(status_code=422, detail="employee_id and task_date are required") from None
    employee = db.get(Employee, employee_id)
    if employee is None:
        raise HTTPException(status_code=404, detail="Employee not found")
    title = str(payload.get("title", "")).strip()
    if not title:
        raise HTTPException(status_code=422, detail="title is required")
    priority = str(payload.get("priority", "NORMAL")).upper()
    if priority not in {"LOW", "NORMAL", "HIGH", "URGENT"}:
        raise HTTPException(status_code=422, detail="Invalid priority")
    task = DayTask(
        employee_id=employee_id,
        assigned_by_id=user.id,
        title=title,
        description=str(payload.get("description", "")).strip(),
        task_date=task_date,
        priority=priority,
        status="ASSIGNED",
    )
    db.add(task)
    db.commit()
    db.refresh(task)
    record_audit(db, user, "day_task.assigned", "day_task", str(task.id), {
        "employee_id": str(employee_id),
        "task_date": task_date.isoformat(),
    })
    return _task_response(task, employee, db)


@router.patch("/admin/tasks/{task_id}")
def update_admin_task(
    task_id: uuid.UUID,
    payload: dict,
    user: User = Depends(require_roles(Role.SUPER_ADMIN, Role.HR_ADMIN, Role.MANAGER)),
    db: Session = Depends(get_db),
) -> dict:
    task = db.get(DayTask, task_id)
    if task is None:
        raise HTTPException(status_code=404, detail="Task not found")
    if "status" in payload:
        status_value = str(payload["status"]).upper()
        if status_value not in {"ASSIGNED", "IN_PROGRESS", "COMPLETED", "CANCELLED"}:
            raise HTTPException(status_code=422, detail="Invalid status")
        task.status = status_value
    if "title" in payload:
        title = str(payload["title"]).strip()
        if not title:
            raise HTTPException(status_code=422, detail="title is required")
        task.title = title
    if "description" in payload:
        task.description = str(payload["description"]).strip()
    if "priority" in payload:
        priority = str(payload["priority"]).upper()
        if priority not in {"LOW", "NORMAL", "HIGH", "URGENT"}:
            raise HTTPException(status_code=422, detail="Invalid priority")
        task.priority = priority
    db.commit()
    db.refresh(task)
    employee = db.get(Employee, task.employee_id)
    record_audit(db, user, "day_task.updated", "day_task", str(task.id), {"status": task.status})
    return _task_response(task, employee, db)


@router.delete("/admin/tasks/{task_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_admin_task(
    task_id: uuid.UUID,
    user: User = Depends(require_roles(Role.SUPER_ADMIN, Role.HR_ADMIN, Role.MANAGER)),
    db: Session = Depends(get_db),
) -> None:
    task = db.get(DayTask, task_id)
    if task is None:
        raise HTTPException(status_code=404, detail="Task not found")
    db.delete(task)
    db.commit()
    record_audit(db, user, "day_task.deleted", "day_task", str(task_id), {})


@router.get("/tasks/my-tasks")
def my_tasks(
    task_date: date | None = None,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> list[dict]:
    if user.employee_id is None:
        return []
    statement = select(DayTask).where(DayTask.employee_id == user.employee_id)
    if task_date is not None:
        statement = statement.where(DayTask.task_date == task_date)
    tasks = db.execute(statement.order_by(DayTask.task_date.desc(), DayTask.created_at.desc())).scalars().all()
    employee = db.get(Employee, user.employee_id)
    return [_task_response(task, employee, db) for task in tasks]
