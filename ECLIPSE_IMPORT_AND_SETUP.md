# Eclipse IDE Import & Run Guide (Windows)

Follow these steps to import `StationeryShopManagement.zip` directly into Eclipse IDE on Windows and run it.

## 1. Prerequisites
- **Java JDK 21** (or newer LTS JDK)
- **Eclipse IDE for Java Developers** (includes Maven m2e plugin)
- **MySQL 8.4** (via Docker Desktop `docker compose up -d`, or local MySQL Server on Windows)

## 2. Import the ZIP into Eclipse
1. Extract `StationeryShopManagement.zip` to a folder on your PC (for example, `C:\Projects\StationeryShopManagement`).
2. Open **Eclipse IDE**.
3. Go to **File -> Import...**
4. Expand **Maven**, select **Existing Maven Projects**, and click **Next**.
5. Click **Browse...**, choose the extracted `StationeryShopManagement` folder (the folder containing `pom.xml`), and click **Finish**.
6. Wait a moment for Eclipse Maven (m2e) to download JavaFX 21 and MySQL Connector/J dependencies.

## 3. Start & Initialize MySQL
- **Using Docker Compose:**
  1. Copy `.env.example` to `.env` and update passwords.
  2. Run `docker compose up -d` in the project folder. `database/schema.sql` runs automatically.
- **Using Local Windows MySQL:**
  1. Execute `database/schema.sql` using MySQL Workbench or `mysql -u root -p < database/schema.sql`.

## 4. Run the Application in Eclipse
1. In Eclipse **Package Explorer**, expand `src/main/java` -> `com.stationery`.
2. Right-click **`Launcher.java`** -> **Run As -> Java Application**.
   *(Use `Launcher.java` instead of `MainApp.java` so Eclipse launches JavaFX cleanly without manual `--module-path` VM arguments.)*
3. On the Login screen, click **Configure MySQL Connection** to enter and test your MySQL host, port, database (`stationery_shop`), username, and password (saved locally to `config/db.properties`).
4. Sign in with the initial setup admin user (`admin` / `Admin@123`) and change the password in **Settings**.

## 5. Troubleshooting
- **JavaFX Error (`JavaFX runtime components are missing`):** Make sure you ran `Launcher.java` (not `MainApp.java`), or run via Maven: Right-click `pom.xml` -> **Run As -> Maven build...** -> Goals: `javafx:run`.
- **MySQL Connection Refused:** Verify MySQL is running on port `3306` (`docker ps` or Windows Services `MySQL80`) and check credentials in `config/db.properties`.
- **Eclipse Build Path Warning:** Right-click the project -> **Maven -> Update Project...** -> Check **Force Update of Snapshots/Releases** -> **OK**.
