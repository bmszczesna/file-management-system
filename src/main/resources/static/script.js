let currentUsername = "";

/* =========================================
   JWT – pomocnicze funkcje
   ========================================= */

// Zapis tokenu JWT w cookie (prosto, bez Secure, będzie działać lokalnie)
function setJwtToken(token) {
    if (!token) return;
    document.cookie = "jwt=" + token + "; Path=/; SameSite=Lax";
}

// Pobranie tokenu JWT z cookie
function getJwtToken() {
    return document.cookie
        .split("; ")
        .find(row => row.startsWith("jwt="))
        ?.split("=")[1];
}

/* =========================================
   1. REJESTRACJA I LOGOWANIE
   ========================================= */

async function performAction(endpoint) {
    const userField = document.getElementById("username").value;
    const passField = document.getElementById("password").value;
    const resultField = document.getElementById("result");
    const btn = document.querySelector("button");

    if (!userField || !passField) {
        showResult("Wypełnij pola", "red");
        return;
    }
    setLoading(true, btn);

    try {
        const response = await fetch(endpoint, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ username: userField, password: passField })
        });
        const text = await response.text();
        if (response.ok) {
            showResult("Sukces: " + text, "green");
            if (endpoint.includes("register")) {
                setTimeout(() => window.location.href = "login.html", 1500);
            }
        } else {
            showResult(text, "red");
        }
    } catch (e) {
        showResult("Błąd sieci", "red");
    } finally {
        setLoading(false, btn);
    }
}

async function performLogin() {
    const userField = document.getElementById("username").value;
    const passField = document.getElementById("password").value;
    const btn = document.querySelector("#step-1 button");

    currentUsername = userField;
    setLoading(true, btn);

    try {
        const response = await fetch('/api/login', {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ username: userField, password: passField })
        });

        if (response.ok) {
            const data = await response.json();

            // SCENARIUSZ 1: Użytkownik ma 2FA -> Pokaż pole na kod
            if (data.status === "2FA_REQUIRED") {
                document.getElementById("step-1").style.display = "none";
                document.getElementById("step-2").style.display = "block";
                showResult("", "black");
            }
            // SCENARIUSZ 2: Brak 2FA -> WYMUŚ KONFIGURACJĘ
            else if (data.status === "2FA_SETUP_REQUIRED") {
                window.location.href = "setup-2fa.html?user=" + encodeURIComponent(data.username || currentUsername);
            }
            // (Opcjonalnie) SCENARIUSZ 3: Sukces (jeśli kiedyś backend zwróci SUCCESS z tokenem)
            else if (data.status === "SUCCESS") {
                if (data.token) {
                    setJwtToken(data.token);
                }
                window.location.href = "dashboard.html?user=" + encodeURIComponent(currentUsername);
            }
        } else {
            showResult(await response.text(), "red");
        }
    } catch (e) {
        console.error(e);
        showResult("Błąd połączenia z serwerem.", "red");
    } finally {
        setLoading(false, btn);
    }
}

async function performVerification() {
    const code = document.getElementById("code").value;
    const btn = document.querySelector("#step-2 button");
    setLoading(true, btn);

    try {
        const response = await fetch('/api/verify-totp', {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ username: currentUsername, code: code })
        });

        if (response.ok) {
            const data = await response.json();

            // Zapisujemy token JWT zwrócony przez backend
            if (data.token) {
                setJwtToken(data.token);
            }

            showResult("Zalogowano!", "green");
            setTimeout(() => {
                window.location.href = "dashboard.html?user=" + encodeURIComponent(currentUsername);
            }, 1000);
        } else {
            showResult("Zły kod", "red");
        }
    } catch (e) {
        console.error(e);
        showResult("Błąd połączenia z serwerem.", "red");
    } finally {
        setLoading(false, btn);
    }
}

/* =========================================
   2. SETUP 2FA (setup-2fa.html)
   ========================================= */

async function initSetup2FA() {
    // Sprawdza, czy jesteśmy na stronie setupu
    if (!window.location.pathname.includes("setup-2fa.html")) return;

    const user = new URLSearchParams(window.location.search).get('user');
    if (!user) return;

    const response = await fetch('/api/setup-2fa', {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ username: user })
    });

    if (response.ok) {
        const data = await response.json();
        new QRCode(document.getElementById("qrcode"), {
            text: data.qrCodeUrl,
            width: 150,
            height: 150
        });
    }
}

async function verifyAndActivate() {
    const user = new URLSearchParams(window.location.search).get('user');
    const code = document.getElementById("setupCode").value;
    const btn = document.querySelector("button");
    setLoading(true, btn);

    try {
        const response = await fetch('/api/verify-totp', {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ username: user, code: code })
        });

        if (response.ok) {
            const data = await response.json();

            if (data.token) {
                setJwtToken(data.token);
            }

            showResult("Konto zabezpieczone!", "green");
            setTimeout(() => {
                window.location.href = "dashboard.html?user=" + encodeURIComponent(user);
            }, 1500);
        } else {
            showResult("Zły kod", "red");
        }
    } catch (e) {
        console.error(e);
        showResult("Błąd połączenia z serwerem.", "red");
    } finally {
        setLoading(false, btn);
    }
}

/* =========================================
   3. OBSŁUGA PLIKÓW (DASHBOARD)
   ========================================= */

async function handleFileSelect() {
    const fileInput = document.getElementById("fileInput");
    const statusMsg = document.getElementById("statusMessage");
    const uploadBtn = document.querySelector(".upload-btn");

    const urlParams = new URLSearchParams(window.location.search);
    const currentUser = urlParams.get('user');

    if (fileInput.files.length > 0) {
        const file = fileInput.files[0];

        statusMsg.innerText = "Wysyłanie: " + file.name + "...";
        statusMsg.style.color = "blue";
        if (uploadBtn) uploadBtn.disabled = true;

        const formData = new FormData();
        formData.append("file", file);
        formData.append("user", currentUser);

        try {
            const response = await fetch('/api/files/upload', {
                method: 'POST',
                headers: {
                    "Authorization": "Bearer " + getJwtToken()
                },
                body: formData
            });

            if (response.ok) {
                statusMsg.innerText = "Sukces! Plik przesłany.";
                statusMsg.style.color = "green";
                loadFiles(); // Odśwież listę
            } else {
                statusMsg.innerText = "Błąd wysyłania.";
                statusMsg.style.color = "red";
            }
        } catch (error) {
            console.error(error);
            statusMsg.innerText = "Błąd połączenia.";
            statusMsg.style.color = "red";
        } finally {
            if (uploadBtn) uploadBtn.disabled = false;
            fileInput.value = "";
        }
    }
}

async function loadFiles() {
    const urlParams = new URLSearchParams(window.location.search);
    const currentUser = urlParams.get('user');
    const tbody = document.getElementById("fileListBody");

    // Jeśli nie ma usera lub tabeli w HTML, przerywamy
    if (!currentUser || !tbody) return;

    try {
        const response = await fetch(`/api/files/list?user=${encodeURIComponent(currentUser)}`, {
            headers: {
                "Authorization": "Bearer " + getJwtToken()
            }
        });

        if (response.ok) {
            const files = await response.json();
            tbody.innerHTML = ""; // Czyścimy tabelę

            if (files.length === 0) {
                tbody.innerHTML =
                    "<tr><td colspan='5' style='text-align:center; padding: 20px; color: #666;'>Brak plików. Wyślij coś!</td></tr>";
                return;
            }

            files.forEach(file => {
                const date = new Date(file.uploadDate).toLocaleString();

                // Dobieranie ikony
                let iconClass = "fa-file";
                if (file.filename.toLowerCase().endsWith(".pdf")) iconClass = "fa-file-pdf pdf";
                else if (file.filename.match(/\.(jpg|jpeg|png|gif)$/i)) iconClass = "fa-file-image img";
                else if (file.filename.toLowerCase().endsWith(".zip")) iconClass = "fa-file-zipper zip";

                const row = document.createElement("tr");
                row.innerHTML = `
                    <td><i class="fa-solid ${iconClass} file-icon"></i></td>
                    <td class="file-name">${file.filename}</td>
                    <td>${date}</td>
                    <td>${file.size}</td>
                    <td class="actions">
                        <a href="/api/files/download/${file.id}" class="icon-btn download" title="Pobierz">
                            <i class="fa-solid fa-download"></i>
                        </a>
                        
                        <button onclick="deleteFile(${file.id})" class="icon-btn delete" title="Usuń">
                            <i class="fa-solid fa-trash"></i>
                        </button>
                    </td>
                `;
                tbody.appendChild(row);
            });
        }
    } catch (e) {
        console.error("Błąd ładowania plików:", e);
    }
}

async function deleteFile(fileId) {
    if (!confirm("Czy na pewno chcesz trwale usunąć ten plik?")) return;

    const urlParams = new URLSearchParams(window.location.search);
    const currentUser = urlParams.get('user');

    try {
        const response = await fetch(`/api/files/delete/${fileId}?user=${encodeURIComponent(currentUser)}`, {
            method: 'DELETE',
            headers: {
                "Authorization": "Bearer " + getJwtToken()
            }
        });

        if (response.ok) {
            loadFiles(); // odświeżamy listę
        } else {
            alert("Nie udało się usunąć pliku. Błąd serwera.");
        }
    } catch (e) {
        console.error(e);
        alert("Błąd połączenia.");
    }
}

/* =========================================
   4. INICJALIZACJA I UI (GŁÓWNY ONLOAD)
   ========================================= */

window.onload = function () {
    const params = new URLSearchParams(window.location.search);
    const user = params.get("user");

    // Logika Dashboardu
    if (window.location.pathname.includes("dashboard.html")) {
        const displayElement = document.getElementById("displayUsername");
        if (displayElement) {
            displayElement.innerText = user || "Gość";
        }
        loadFiles(); // Ładujemy pliki przy wejściu
    }

    // Logika Setupu 2FA
    if (window.location.pathname.includes("setup-2fa.html")) {
        initSetup2FA();
    }
};

function logout() {
    if (confirm("Czy na pewno chcesz się wylogować?")) {
        // Możesz tu też wyczyścić cookie z JWT, jeśli chcesz:
        // document.cookie = "jwt=; Path=/; Max-Age=0";
        window.location.href = "login.html";
    }
}

function showResult(text, color) {
    const el = document.getElementById("result");
    if (el) {
        el.innerText = text;
        el.style.color = (color === "green") ? "var(--success-color)" : "var(--error-color)";
        el.classList.add("visible");
    }
}

function setLoading(isLoading, btn) {
    if (!btn) return;
    const s = btn.querySelector(".spinner");
    if (isLoading) {
        btn.disabled = true;
        if (s) s.style.display = "block";
    } else {
        btn.disabled = false;
        if (s) s.style.display = "none";
    }
}

function togglePassword() {
    const inp = document.getElementById("password");
    if (inp) inp.type = inp.type === "password" ? "text" : "password";
}

/* =========================================
   5. PANEL ADMINISTRATORA – LOGBOOK
   ========================================= */

async function loadLogs() {
    // Sprawdzamy, czy jesteśmy na stronie admina
    if (!window.location.pathname.includes("admin.html")) return;

    const tbody = document.getElementById("logTableBody");
    if (!tbody) return;

    tbody.innerHTML =
        '<tr><td colspan="4" style="text-align:center;">Pobieranie danych z Azure SQL...</td></tr>';

    try {
        const response = await fetch('/api/logs', {
            headers: {
                "Authorization": "Bearer " + getJwtToken()
            }
        });

        if (response.ok) {
            const logs = await response.json();
            tbody.innerHTML = ""; // Wyczyść komunikat ładowania

            logs.forEach(log => {
                const row = `
                    <tr>
                        <td>#${log.id}</td>
                        <td style="font-weight:bold;">${log.username}</td>
                        <td style="color: ${log.action.includes('FAIL') ? 'red' : 'green'}">
                            ${log.action}
                        </td>
                        <td>${new Date(log.timestamp).toLocaleString('pl-PL')}</td>
                    </tr>
                `;
                tbody.innerHTML += row;
            });
        } else {
            tbody.innerHTML =
                '<tr><td colspan="4" style="color:red;">Błąd pobierania logów.</td></tr>';
        }
    } catch (e) {
        console.error(e);
        tbody.innerHTML =
            '<tr><td colspan="4" style="color:red;">Błąd połączenia.</td></tr>';
    }
}

// Uruchom funkcję automatycznie po załadowaniu strony (panel admina)
window.addEventListener('load', loadLogs);

/* =========================================
   6. ENTER TO LOGIN / VERIFY
   ========================================= */

document.addEventListener("keydown", function (event) {
    if (event.key === "Enter") {

        // LOGOWANIE (step 1)
        if (document.getElementById("step-1") &&
            document.getElementById("step-1").style.display !== "none") {

            const username = document.getElementById("username");
            const password = document.getElementById("password");

            if (username && password) {
                performLogin();
                event.preventDefault();
            }
        }

        // WERYFIKACJA KODU 2FA (step 2)
        if (document.getElementById("step-2") &&
            document.getElementById("step-2").style.display !== "none") {

            const code = document.getElementById("code");
            if (code) {
                performVerification();
                event.preventDefault();
            }
        }

        // SETUP 2FA
        if (window.location.pathname.includes("setup-2fa.html")) {
            const code = document.getElementById("setupCode");
            if (code) {
                verifyAndActivate();
                event.preventDefault();
            }
        }
    }
});

/* =========================================
   7. WYSZUKIWANIE / FILTROWANIE + LINKI
   ========================================= */

document.addEventListener("DOMContentLoaded", function () {
    const searchInput = document.querySelector(".search-box input"); // Znajdź pole wyszukiwania

    if (searchInput) {
        // Nasłuchuj każdego wciśnięcia klawisza (keyup)
        searchInput.addEventListener("keyup", function () {
            const filter = searchInput.value.toLowerCase();
            const rows = document.querySelectorAll("#fileListBody tr");

            rows.forEach(row => {
                const fileNameCell = row.querySelector("td.file-name");

                if (fileNameCell) {
                    const fileName = fileNameCell.textContent.toLowerCase();
                    if (fileName.includes(filter)) {
                        row.style.display = "";
                    } else {
                        row.style.display = "none";
                    }
                }
            });
        });

        // --- PRZEKIEROWANIE DO LOGBOOK Z ZACHOWANIEM UŻYTKOWNIKA ---
        window.addEventListener("load", () => {
            const params = new URLSearchParams(window.location.search);
            const user = params.get("user");

            const logbookLink = document.getElementById("logbookLink");
            if (logbookLink && user) {
                logbookLink.href = "admin.html?user=" + encodeURIComponent(user);
            }
        });
    }
});

// --- POWRÓT Z LOGBOOKA Z INFORMACJĄ O UŻYTKOWNIKU ---
window.addEventListener("load", () => {
    if (!window.location.pathname.includes("admin.html")) return;

    const params = new URLSearchParams(window.location.search);
    const user = params.get("user");

    const back = document.getElementById("backToDashboard");
    if (back && user) {
        back.href = "dashboard.html?user=" + encodeURIComponent(user);
    }
});
