import argparse
from getpass import getpass

from sqlalchemy import select

from app.db import SessionLocal
from app.models import Employee, ExpenseCategory, Role, User
from app.security import hash_password


def create_user(args: argparse.Namespace) -> None:
    password = getpass("Password: ")
    confirmation = getpass("Confirm password: ")
    if len(password) < 12 or password != confirmation:
        raise SystemExit("Passwords must match and contain at least 12 characters.")
    with SessionLocal.begin() as db:
        if db.scalar(select(User.id).where(User.username == args.username)):
            raise SystemExit("Username already exists.")
        role = Role(args.role)
        employee = None
        if args.employee_code:
            employee = db.scalar(
                select(Employee).where(Employee.employee_code == args.employee_code)
            )
            if employee is None:
                if not args.name or not args.email:
                    raise SystemExit(
                        "A new employee requires --name and --email with --employee-code."
                    )
                employee = Employee(
                    employee_code=args.employee_code,
                    full_name=args.name,
                    email=args.email,
                )
                db.add(employee)
                db.flush()
            elif args.name and args.name != employee.full_name:
                raise SystemExit("The employee code exists with a different name.")
        if role in {Role.EMPLOYEE, Role.MANAGER} and employee is None:
            raise SystemExit("Employee and manager users require an existing employee record.")
        db.add(
            User(
                username=args.username,
                password_hash=hash_password(password),
                role=role,
                employee_id=employee.id if employee else None,
            )
        )
    print("User created.")


def seed_categories(_: argparse.Namespace) -> None:
    names = (
        "Petrol",
        "Parking",
        "Toll",
        "Food",
        "Hotel",
        "Taxi",
        "Bus",
        "Train",
        "Office stationery",
        "Customer meeting",
        "Miscellaneous",
    )
    with SessionLocal.begin() as db:
        existing = set(db.scalars(select(ExpenseCategory.name)))
        db.add_all(
            ExpenseCategory(name=name)
            for name in names
            if name not in existing
        )
    print("Expense categories are ready.")


def main() -> None:
    parser = argparse.ArgumentParser(prog="officetrack-api")
    commands = parser.add_subparsers(dest="command", required=True)
    create_user_command = commands.add_parser("create-user")
    create_user_command.add_argument("--username", required=True)
    create_user_command.add_argument(
        "--role", required=True, choices=[role.value for role in Role]
    )
    create_user_command.add_argument("--employee-code")
    create_user_command.add_argument("--name")
    create_user_command.add_argument("--email")
    create_user_command.set_defaults(handler=create_user)
    category_command = commands.add_parser("seed-categories")
    category_command.set_defaults(handler=seed_categories)
    args = parser.parse_args()
    args.handler(args)


if __name__ == "__main__":
    main()
