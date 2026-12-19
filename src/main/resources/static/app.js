const state = {
  userId: sessionStorage.getItem("ehr.userId") || "",
  role: sessionStorage.getItem("ehr.role") || "",
  displayName: sessionStorage.getItem("ehr.displayName") || "",
  expectedRole: ""
};

let opDoctors = [];
let latestOpRegistration = null;
state.adminUsersFilter = "DOCTOR";

const doctorSpecialties = [
  ["GENERAL_PRACTICE", "General practice"], ["ORTHOPEDICS", "Orthopedics"],
  ["FAMILY_MEDICINE", "Family medicine"], ["INTERNAL_MEDICINE", "Internal medicine"],
  ["EMERGENCY_MEDICINE", "Emergency medicine"],
  ["CARDIOLOGY", "Cardiology"], ["PEDIATRICS", "Pediatrics"],
  ["DERMATOLOGY", "Dermatology"], ["GYNECOLOGY", "Gynecology"],
  ["NEUROLOGY", "Neurology"], ["ENT", "Ear, nose and throat (ENT)"],
  ["OPHTHALMOLOGY", "Ophthalmology"], ["PSYCHIATRY", "Psychiatry"],
  ["DENTISTRY", "Dentistry"], ["UROLOGY", "Urology"], ["ONCOLOGY", "Oncology"],
  ["RADIOLOGY", "Radiology"],
  ["INFECTIOUS_DISEASE", "Infectious disease"], ["HEMATOLOGY", "Hematology"],
  ["RHEUMATOLOGY", "Rheumatology"],
  ["ENDOCRINOLOGY", "Endocrinology"], ["GASTROENTEROLOGY", "Gastroenterology"],
  ["PULMONOLOGY", "Pulmonology"], ["NEPHROLOGY", "Nephrology"],
  ["SURGERY", "General surgery"], ["PLASTIC_SURGERY", "Plastic surgery"],
  ["VASCULAR_SURGERY", "Vascular surgery"], ["SPORTS_MEDICINE", "Sports medicine"],
  ["CRITICAL_CARE", "Critical care"], ["ANESTHESIOLOGY", "Anesthesiology"],
  ["GERIATRICS", "Geriatrics"], ["PALLIATIVE_CARE", "Palliative care"],
  ["SLEEP_MEDICINE", "Sleep medicine"],
  ["PHYSIOTHERAPY", "Physiotherapy"], ["OTHER", "Other specialty"]
];
const opTreatmentLabels = {
  GENERAL_PRACTICE: "General consultation (fever, cold, cough)",
  FAMILY_MEDICINE: "Family medicine (general health concerns)",
  INTERNAL_MEDICINE: "Internal medicine (adult health)",
  EMERGENCY_MEDICINE: "Urgent care assessment",
  ORTHOPEDICS: "Bone, joint, muscle, or back pain",
  CARDIOLOGY: "Heart and circulation concerns",
  PEDIATRICS: "Child health consultation",
  DERMATOLOGY: "Skin conditions or rash",
  GYNECOLOGY: "Women's health consultation",
  NEUROLOGY: "Headache, nerve, or movement concerns",
  ENT: "Ear, nose, or throat concerns",
  OPHTHALMOLOGY: "Eye care consultation",
  GASTROENTEROLOGY: "Digestive or stomach concerns",
  PULMONOLOGY: "Breathing or lung concerns",
  DENTISTRY: "Dental care consultation",
  PHYSIOTHERAPY: "Physiotherapy or rehabilitation",
  OTHER: "Other specialist consultation"
};

function specialtyLabel(value) {
  return doctorSpecialties.find(([key, label]) => key === value || label.toLowerCase() === String(value || "").toLowerCase())?.[1] || "General practice";
}

function specialtyCode(value) {
  const text = String(value || "").trim();
  return doctorSpecialties.find(([key, label]) => key === text || label.toLowerCase() === text.toLowerCase())?.[0]
    || text.toUpperCase().replaceAll(" ", "_") || "GENERAL_PRACTICE";
}

function populateOpTreatmentTypes(selected = "GENERAL_PRACTICE") {
  const select = byId("opTreatmentType");
  select.replaceChildren();
  const availableSpecialties = new Set(opDoctors.map((doctor) => doctor.specialty));
  doctorSpecialties.filter(([value]) => availableSpecialties.has(value)).forEach(([value, label]) => {
    const option = document.createElement("option");
    option.value = value;
    option.textContent = opTreatmentLabels[value] || `${label} consultation`;
    select.append(option);
  });
  if (!select.options.length) {
    const option = document.createElement("option");
    option.value = "";
    option.textContent = "No verified doctor specialties are available";
    select.append(option);
    select.disabled = true;
  } else {
    select.disabled = false;
    select.value = availableSpecialties.has(selected) ? selected : select.options[0].value;
  }
}

function populateSpecialtySelect(select, selected = "GENERAL_PRACTICE") {
  select.replaceChildren();
  doctorSpecialties.forEach(([value, label]) => {
    const option = document.createElement("option");
    option.value = value;
    option.textContent = label;
    select.append(option);
  });
  select.value = selected;
}

["ehr.jwt", "ehr.userId", "ehr.role", "ehr.displayName"].forEach((key) => localStorage.removeItem(key));

const byId = (id) => document.getElementById(id);

function notify(message, type = "info") {
  const feedback = byId("feedback");
  feedback.textContent = message;
  feedback.className = `feedback ${type}`;
  feedback.hidden = false;
}

function clearNotice() {
  byId("feedback").hidden = true;
}

async function api(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (options.body !== undefined && !(options.body instanceof FormData)) headers["Content-Type"] = "application/json";
  const method = (options.method || "GET").toUpperCase();
  if (!["GET", "HEAD", "OPTIONS", "TRACE"].includes(method) && !headers.Authorization) {
    if (!csrfCookie()) await fetch("/api/auth/csrf", { credentials: "same-origin" });
    const csrf = csrfCookie();
    if (csrf) headers["X-XSRF-TOKEN"] = csrf;
  }

  let response;
  try {
    response = await fetch(path, { ...options, headers, credentials: "same-origin" });
  } catch {
    throw new Error("Cannot reach the application server. Check that the app is running and try again.");
  }

  const text = await response.text();
  let body = null;
  if (text) {
    try { body = JSON.parse(text); } catch { body = text; }
  }
  if (!response.ok) {
    let message = typeof body === "string" ? body : body?.message || body?.error;
    if (response.status === 403 && (!message || message === "Forbidden")) {
      if (path === "/api/auth/login") {
        message = "This doctor account is waiting for administrator verification.";
      } else if (path.startsWith("/api/admin/")) {
        message = "Administrator access is required. Sign in with the configured administrator account.";
      } else {
        message = "This account does not have permission to perform that action.";
      }
    }
    throw new Error(message || `Request failed (${response.status})`);
  }
  return body;
}

function csrfCookie() {
  const item = document.cookie.split(";").map((part) => part.trim()).find((part) => part.startsWith("XSRF-TOKEN="));
  return item ? decodeURIComponent(item.substring("XSRF-TOKEN=".length)) : "";
}

async function loadPublicDoctors() {
  opDoctors = await api("/api/op/doctors");
  [byId("registerSpecialty"), byId("adminSpecialty")].forEach((select) => {
    populateSpecialtySelect(select);
  });
  const specialtyFilters = new Set(opDoctors.map((doctor) => doctor.specialty));
  const selectedTreatment = specialtyFilters.has("GENERAL_PRACTICE")
    ? "GENERAL_PRACTICE" : (opDoctors[0]?.specialty || "GENERAL_PRACTICE");
  populateOpTreatmentTypes(selectedTreatment);
  byId("patientDoctorSpecialty").replaceChildren();
  const patientSelect = byId("patientDoctorSpecialty");
  [patientSelect].forEach((select) => {
    select.replaceChildren();
    doctorSpecialties.filter(([value]) => specialtyFilters.has(value)).forEach(([value, label]) => {
      const option = document.createElement("option");
      option.value = value;
      option.textContent = label;
      select.append(option);
    });
    if (!select.options.length) {
      const option = document.createElement("option");
      option.value = "";
      option.textContent = "No verified specialties available";
      select.append(option);
      select.disabled = true;
    }
  });
  refreshOpDoctorSelects();
}

function refreshOpDoctorSelects() {
  const opSpecialty = byId("opTreatmentType").value;
  const patientSpecialty = byId("patientDoctorSpecialty")?.value || "";
  const doctor = opDoctors.find((item) => item.specialty === opSpecialty);
  byId("opDoctorId").value = doctor ? String(doctor.doctorId) : "";
  byId("opAssignedDoctor").textContent = doctor
    ? `${doctor.displayName} · ${specialtyLabel(doctor.specialty)}`
    : "No doctor is registered for this treatment type";
  byId("opRegisterSubmit").disabled = !doctor;
  const choices = [{ select: byId("careDoctorEmail"), specialty: patientSpecialty, value: (item) => String(item.doctorId) }];
  choices.forEach(({ select, specialty, value }) => {
    if (!select) return;
    const current = select.value;
    select.replaceChildren();
    opDoctors.filter((doctor) => !specialty || doctor.specialty === specialty).forEach((doctor) => {
      const option = document.createElement("option");
      option.value = value(doctor);
      option.textContent = `${doctor.displayName} · ${specialtyLabel(doctor.specialty)}`;
      select.append(option);
    });
    if (select.options.length) select.value = Array.from(select.options).some((option) => option.value === current)
      ? current : select.options[0].value;
    else {
      const option = document.createElement("option");
      option.value = "";
      option.textContent = "No verified doctors available";
      select.append(option);
    }
    select.disabled = !select.options.length || !select.options[0].value;
  });
}

function setSession(result) {
  state.userId = String(result.userId);
  state.role = result.role;
  state.displayName = result.displayName || "";
  sessionStorage.setItem("ehr.userId", state.userId);
  sessionStorage.setItem("ehr.role", state.role);
  sessionStorage.setItem("ehr.displayName", state.displayName);
  updateWorkspace();
  clearNotice();
}

function clearSession() {
  state.userId = "";
  state.role = "";
  state.displayName = "";
  ["ehr.userId", "ehr.role", "ehr.displayName"].forEach((key) => sessionStorage.removeItem(key));
  ["patientRecords", "doctorRecords", "adminUsers",
    "recordDetail", "doctorRecordDetail", "chainBlocks", "patientRequests",
    "doctorRequests", "adminDeletionRequests", "adminRequests", "adminPatientRecords",
    "adminAllRecords"].forEach((id) => byId(id)?.replaceChildren());
  byId("feedback").textContent = "";
  byId("feedback").hidden = true;
  updateWorkspace();
}

function updateWorkspace() {
  const signedIn = Boolean(state.userId && state.role);
  document.body.classList.toggle("home-view", !signedIn && byId("authPanel").hidden);
  document.body.classList.remove("auth-view");
  document.body.classList.toggle("workspace-view", signedIn);
  byId("homeDashboard").hidden = signedIn;
  byId("authPanel").hidden = true;
  byId("workspace").hidden = !signedIn;
  byId("navProfile").hidden = !signedIn;
  byId("navSignup").hidden = signedIn;
  byId("navSignin").hidden = signedIn;
  byId("patientSpace").hidden = state.role !== "PATIENT";
  byId("doctorSpace").hidden = state.role !== "DOCTOR";
  byId("adminSpace").hidden = state.role !== "ADMIN";
  byId("ledgerSection").hidden = state.role !== "ADMIN";
  byId("profilePanel").hidden = !signedIn;
  byId("patientRecordProfile").hidden = state.role !== "PATIENT";
  if (state.role === "PATIENT" || state.role === "DOCTOR") {
    const roleSpace = byId(state.role === "PATIENT" ? "patientSpace" : "doctorSpace");
    const roleMain = roleSpace.querySelector(".role-main");
    if (state.role === "PATIENT") roleMain.prepend(byId("patientRecordProfile"));
    byId("profilePanel").hidden = true;
  } else {
    byId("workspace").insertBefore(byId("profilePanel"), byId("patientSpace"));
    document.querySelectorAll("[data-profile-basics]").forEach((item) => { item.hidden = false; });
    byId("profilePanel").hidden = true;
  }
  byId("navProfile").hidden = true;
  byId("navAbout").hidden = signedIn;
  byId("navExplore").hidden = false;
  byId("navDashboard").hidden = signedIn;
  if (!signedIn) return;

  byId("welcomeTitle").textContent = `${state.role === "ADMIN" ? "Administrator" : state.role === "DOCTOR" ? "Doctor" : "Patient"} Dashboard`;
  byId("identity").textContent = `${state.role} · Account #${state.userId}`;
  if (state.role === "PATIENT") {
    byId("patientSidebarAccount").textContent = `#${state.userId}`;
    byId("patientMetricId").textContent = `#${state.userId}`;
    setWorkspaceView("dashboard");
    loadPatientData().catch((error) => notify(error.message, "error"));
  } else if (state.role === "DOCTOR") {
    byId("doctorSidebarAccount").textContent = `#${state.userId}`;
    byId("doctorMetricId").textContent = `#${state.userId}`;
    setWorkspaceView("dashboard");
    loadDoctorAllRecords().catch((error) => notify(error.message, "error"));
    loadDoctorRequests().catch((error) => notify(error.message, "error"));
  } else if (state.role === "ADMIN") {
    setAdminView("overview");
    loadAdminAllRecords().catch((error) => notify(error.message, "error"));
    loadAdminUsers().catch((error) => notify(error.message, "error"));
    loadOpRegistrations().catch((error) => notify(error.message, "error"));
    loadAdminDeletionRequests().catch((error) => notify(error.message, "error"));
    loadAdminRequests().catch((error) => notify(error.message, "error"));
  }
  loadProfile().catch((error) => notify(error.message, "error"));
  if (state.role === "ADMIN") loadChain().catch((error) => notify(error.message, "error"));
}

function setAdminView(view) {
  const main = byId("adminSpace").querySelector(".admin-main");
  main.querySelectorAll(":scope > .card, :scope > .dashboard-metrics").forEach((panel) => {
    const overviewPanel = panel.id === "adminRecordsCard" || panel.id === "adminOpCard";
    panel.hidden = view === "overview"
      ? !overviewPanel && panel.id !== "adminMetrics"
      : panel.id !== view && !(view === "adminRequestsCard" && panel.id === "adminDeletionCard");
  });
}

function setWorkspaceView(view) {
  if (state.role !== "PATIENT" && state.role !== "DOCTOR") return;
  state.workspaceView = view;
  const roleSpace = byId(state.role === "PATIENT" ? "patientSpace" : "doctorSpace");
  roleSpace.querySelectorAll("[data-view-panel]").forEach((panel) => {
    panel.hidden = panel.id === "patientCareRequestCard" || panel.dataset.viewPanel !== view;
  });
  roleSpace.querySelectorAll(".dashboard-grid:not([data-view-panel])").forEach((grid) => {
    grid.hidden = Array.from(grid.children).every((child) => child.hidden);
  });
  const isRecordsView = state.role === "PATIENT" && view === "records";
  byId("profilePanel").hidden = true;
  byId("patientRecordProfile").hidden = !isRecordsView;
  roleSpace.querySelectorAll("[data-workspace-view]").forEach((button) => {
    if (button.dataset.workspaceView === "profile") button.hidden = true;
    const active = button.dataset.workspaceView === view;
    button.classList.toggle("is-active", active);
    if (active) button.setAttribute("aria-current", "page");
    else button.removeAttribute("aria-current");
  });
  document.querySelectorAll("[data-profile-basics]").forEach((item) => {
    item.hidden = isRecordsView;
  });
  const labels = {
    dashboard: "Dashboard",
    records: "Medical records",
    requests: "Care requests",
    patients: "Patient accounts",
    "clinical-records": "Clinical records",
    "profile-security": "Profile & security"
  };
  byId("welcomeTitle").textContent = labels[view] || "My workspace";
  window.scrollTo({ top: 0, behavior: "smooth" });
}

function showEmpty(container, message) {
  container.replaceChildren();
  const empty = document.createElement("p");
  empty.className = "empty-state";
  empty.textContent = message;
  container.append(empty);
}

function addText(parent, tag, className, value) {
  const element = document.createElement(tag);
  if (className) element.className = className;
  element.textContent = value;
  parent.append(element);
  return element;
}

function addFormField(parent, label, value) {
  const field = document.createElement("div");
  field.className = "record-detail-field";
  addText(field, "span", "muted", label);
  addText(field, "strong", "record-value", value ?? "Not provided");
  parent.append(field);
}

function patientId() {
  if (state.role !== "PATIENT" || !state.userId) {
    throw new Error("Sign in with a patient account to manage your records.");
  }
  return encodeURIComponent(state.userId);
}

async function loadPatientData() {
  await Promise.all([loadPatientRecords(), loadPatientRequests()]);
}

async function loadProfile() {
  const profile = await api("/api/auth/profile");
  byId("profileDetails").replaceChildren();
  const values = [
    ["Name", profile.displayName],
    ["Email", profile.email],
    ["Role", profile.role],
    ...(profile.specialty ? [["Specialty", specialtyLabel(profile.specialty)]] : []),
    ["Age", profile.age === null ? "Not provided" : profile.age],
    ...(profile.mobileNumber ? [["Mobile", profile.mobileNumber]] : []),
    ...(profile.nationalId ? [["National ID", profile.nationalId]] : []),
    ["Email", profile.email],
    ["Account status", profile.verified ? "Verified" : "Pending administrator approval"]
  ];
  values.forEach(([label, value]) => {
    const item = document.createElement("div");
    addText(item, "span", "muted", label);
    addText(item, "strong", "", String(value));
    byId("profileDetails").append(item);
  });
  if (state.role === "DOCTOR") {
    byId("doctorProfileEmail").value = profile.email;
    byId("doctorProfileName").value = profile.displayName;
    byId("doctorProfileAge").value = profile.age ?? "";
    byId("doctorProfileMobile").value = profile.mobileNumber || "";
    byId("doctorProfileNationalId").value = profile.nationalId || "";
  }
}

async function loadPatientRequests() {
  const requests = await api(`/api/patients/${patientId()}/requests`);
  byId("patientMetricRequests").textContent = String(requests.filter((request) => request.status === "PENDING").length);
  const container = byId("patientRequests");
  container.replaceChildren();
  if (!requests.length) {
    showEmpty(container, "You have not sent a care request.");
    return;
  }
  requests.forEach((request) => {
    const row = document.createElement("div");
    row.className = "list-row";
    const info = document.createElement("div");
    addText(info, "strong", "", request.doctorName);
    addText(info, "span", "request-type-badge", careRequestLabel(request.type));
    addText(info, "span", "muted", `${request.status} · ${request.message}`);
    if (request.response) addText(info, "span", "muted", `Doctor response: ${request.response}`);
    row.append(info);
    container.append(row);
  });
}

async function loadDoctorRequests() {
  const requests = await api("/api/doctor/requests");
  const opRequests = await api("/api/op/doctor/registrations");
  byId("doctorMetricRequests").textContent = String(requests.length + opRequests.length);
  byId("doctorMetricPending").textContent = String(requests.filter((request) => request.status === "PENDING").length + opRequests.filter((request) => request.status === "PENDING").length);
  const container = byId("doctorRequests");
  container.replaceChildren();
  if (!requests.length) {
    showEmpty(container, "There are no patient care requests for you.");
  } else requests.forEach((request) => {
    const row = document.createElement("div");
    row.className = "list-row";
    const info = document.createElement("div");
    addText(info, "strong", "", `${request.patientName}${request.patientAge !== null ? `, age ${request.patientAge}` : ""}`);
    addText(info, "span", "request-type-badge", careRequestLabel(request.type));
    addText(info, "span", "muted", `${request.status} · ${request.message}`);
    if (request.response) addText(info, "span", "muted", `Your response: ${request.response}`);
    row.append(info);
    if (request.status === "PENDING") {
      const respond = document.createElement("button");
      respond.type = "button";
      respond.className = "button-secondary";
      respond.textContent = "Respond";
      respond.addEventListener("click", async () => {
        const response = window.prompt("Write a response for the patient");
        if (!response || !response.trim()) return;
        try {
          await api(`/api/doctor/requests/${request.id}`, {
            method: "PUT",
            body: JSON.stringify({ response: response.trim() })
          });
          await loadDoctorRequests();
          notify("Response sent to the patient.", "success");
        } catch (error) { notify(error.message, "error"); }
      });
      row.append(respond);
    }
    container.append(row);
  });
  renderDoctorOpRequests(opRequests);
}

function renderDoctorOpRequests(registrations) {
  const container = byId("doctorOpRequests");
  container.replaceChildren();
  if (!registrations.length) return showEmpty(container, "No OP appointment requests are assigned to you.");
  registrations.forEach((item) => {
    const row = document.createElement("div");
    row.className = "list-row";
    const info = document.createElement("div");
    addText(info, "strong", "", `${item.registrationNumber} · ${item.patientName} · age ${item.age}`);
    addText(info, "span", "request-type-badge", `${specialtyLabel(item.specialty)} · ${item.status}`);
    addText(info, "span", "muted", `${item.requestedDate} at ${item.requestedTime} · ${item.mobileNumber}${item.email ? ` · ${item.email}` : ""}`);
    addText(info, "span", "muted", `${specialtyLabel(item.treatmentType)} · Symptoms: ${item.treatmentRequest}`);
    if (item.doctorResponse) addText(info, "span", "muted", `Your response: ${item.doctorResponse}`);
    row.append(info);
    if (item.status === "PENDING") {
      [true, false].forEach((accept) => {
        const button = document.createElement("button");
        button.type = "button";
        button.className = accept ? "" : "button-secondary";
        button.textContent = accept ? "Confirm" : "Decline";
        button.addEventListener("click", async () => {
          const response = window.prompt(accept ? "Add appointment instructions (optional):" : "Reason for declining:", "");
          if (response === null || (!accept && !response.trim())) return;
          try {
            await api(`/api/op/doctor/registrations/${encodeURIComponent(item.id)}`, {
              method: "PUT", body: JSON.stringify({ accept, response: response.trim() || (accept ? "Appointment confirmed" : "Request declined") })
            });
            await loadDoctorRequests();
            notify(`OP request ${item.registrationNumber} ${accept ? "confirmed" : "declined"}.`, "success");
          } catch (error) { notify(error.message, "error"); }
        });
        row.append(button);
      });
    }
    container.append(row);
  });
}

async function loadAdminDeletionRequests() {
  const requests = await api("/api/admin/deletion-requests");
  const container = byId("adminDeletionRequests");
  container.replaceChildren();
  if (!requests.length) {
    showEmpty(container, "No record deletion requests are waiting for review.");
    return;
  }
  requests.forEach((request) => {
    const row = document.createElement("div");
    row.className = "list-row";
    const info = document.createElement("div");
    addText(info, "strong", "", `${request.patientName} · Record #${request.recordId}`);
    addText(info, "span", "muted", `Requested by Dr. ${request.doctorName} · ${request.message}`);
    row.append(info);
    ["Approve deletion", "Reject"].forEach((label, index) => {
      const button = document.createElement("button");
      button.type = "button";
      button.className = index === 0 ? "button-danger" : "button-secondary";
      button.textContent = label;
      button.addEventListener("click", async () => {
        const approve = index === 0;
        if (!window.confirm(`${approve ? "Permanently delete" : "Reject deletion of"} record #${request.recordId}?`)) return;
        try {
          await api(`/api/admin/deletion-requests/${request.id}/decision`, {
            method: "POST",
            body: JSON.stringify({ approve })
          });
          await loadAdminDeletionRequests();
          notify(approve ? "Record deleted after approval." : "Deletion request rejected.", "success");
        } catch (error) { notify(error.message, "error"); }
      });
      row.append(button);
    });
    container.append(row);
  });
}

async function loadAdminRequests() {
  const requests = await api("/api/admin/requests");
  const container = byId("adminRequests");
  container.replaceChildren();
  if (!requests.length) {
    showEmpty(container, "No password or profile requests are waiting for review.");
    return;
  }
  requests.forEach((request) => {
    const row = document.createElement("div");
    row.className = "list-row";
    const info = document.createElement("div");
    addText(info, "strong", "", `${request.type.replaceAll("_", " ")} · ${request.targetAccountName} (#${request.targetAccountId})`);
    addText(info, "span", "muted", `Requested by ${request.requestedByName} · ${request.message}`);
    if (request.requestedProfile) {
      const profile = request.requestedProfile;
      addText(info, "span", "muted",
        `Email: ${profile.email} · Age: ${profile.age ?? "not provided"} · Mobile: ${profile.mobileNumber || "not provided"} · National ID: ${profile.nationalId || "not provided"}`);
    }
    row.append(info);
    ["Approve", "Reject"].forEach((label, index) => {
      const button = document.createElement("button");
      button.type = "button";
      button.className = index === 0 ? "button-secondary" : "button-danger";
      button.textContent = label;
      button.addEventListener("click", async () => {
        try {
          await api(`/api/admin/requests/${request.id}/decision`, {
            method: "POST",
            body: JSON.stringify({ approve: index === 0 })
          });
          await loadAdminRequests();
          notify(index === 0 ? "Account change approved." : "Account change request rejected.", "success");
        } catch (error) { notify(error.message, "error"); }
      });
      row.append(button);
    });
    container.append(row);
  });
}

async function loadPatientRecords() {
  const records = await api(`/api/patients/${patientId()}/records`);
  byId("patientMetricRecords").textContent = String(records.length);
  renderRecords(records, byId("patientRecords"), byId("recordDetail"), state.userId);
}

function recordTypeLabel(type) {
  const labels = {
    GENERAL: "General",
    VISIT_NOTE: "Visit note",
    CONSULTATION_NOTE: "Consultation note",
    PROGRESS_NOTE: "Progress note",
    DIAGNOSIS: "Diagnosis",
    PRESCRIPTION: "Prescription",
    LAB_RESULT: "Lab result",
    IMAGING: "Imaging",
    MEDICATION_LIST: "Medication list",
    LAB_REPORT: "Laboratory report",
    IMAGING_REPORT: "Imaging report",
    PROCEDURE_REPORT: "Procedure report",
    DISCHARGE_SUMMARY: "Discharge summary",
    REFERRAL_LETTER: "Referral letter",
    IMMUNIZATION: "Immunization record"
  };
  return labels[type] || labels.GENERAL;
}

const recordTypeOptions = [
  ["CONSULTATION_NOTE", "Consultation note"], ["PROGRESS_NOTE", "Progress note"],
  ["DIAGNOSIS", "Diagnosis"], ["PRESCRIPTION", "Prescription"],
  ["MEDICATION_LIST", "Medication list"], ["LAB_REPORT", "Laboratory report"],
  ["IMAGING_REPORT", "Imaging report"], ["PROCEDURE_REPORT", "Procedure report"],
  ["DISCHARGE_SUMMARY", "Discharge summary"], ["REFERRAL_LETTER", "Referral letter"],
  ["IMMUNIZATION", "Immunization record"],
  ["GENERAL", "General / other"]
];

function careRequestLabel(type) {
  const labels = {
    APPOINTMENT: "Appointment request",
    RECORD_REVIEW: "Record review",
    TREATMENT: "Treatment support",
    MEDICINE: "Medicine question",
    OTHER: "Other care request"
  };
  return labels[type] || type.replaceAll("_", " ");
}

function renderRecords(records, container, detail, patient) {
  container.replaceChildren();
  detail.hidden = true;
  detail.replaceChildren();
  if (!records.length) {
    updateRecordCount(records.length, container);
    showEmpty(container, "No medical records have been added to your profile yet.");
    return;
  }
  updateRecordCount(records.length, container);
  records.forEach((record) => {
    const recordPatient = patient || record.patientId;
    const row = document.createElement("div");
    row.className = "list-row record-list-card";
    const summary = document.createElement("div");
    addText(summary, "strong", "", record.title);
    addText(summary, "span", "record-type-badge", recordTypeLabel(record.recordType));
    const facts = document.createElement("div");
    facts.className = "record-detail-fields";
    addFormField(facts, "Patient", `${record.patientName || "Patient"}${record.patientAge !== null && record.patientAge !== undefined ? ` · Age ${record.patientAge}` : ""}`);
    addFormField(facts, "Diagnosis", record.disease || "Not specified");
    if (state.role !== "PATIENT") addFormField(facts, "Patient ID", `#${record.patientId}`);
    addFormField(facts, "Visit date", formatDate(record.createdAt));
    summary.append(facts);
    const read = document.createElement("button");
    read.type = "button";
    read.className = "button-secondary";
    read.textContent = "Read record";
    read.addEventListener("click", async () => {
      try {
        const item = await api(`/api/patients/${encodeURIComponent(recordPatient)}/records/${record.id}`);
        renderRecordDetail(item, detail, { patientId: recordPatient });
        clearNotice();
      } catch (error) {
        notify(error.message, "error");
      }
    });
    row.append(summary, read);
    if (state.role === "DOCTOR" || state.role === "ADMIN") {
      const isAdmin = state.role === "ADMIN";
      const edit = document.createElement("button");
      edit.type = "button";
      edit.className = "button-secondary";
      edit.textContent = "Edit record";
      edit.addEventListener("click", async () => {
        try {
          const item = await api(`/api/patients/${encodeURIComponent(recordPatient)}/records/${record.id}`);
          openRecordEditor(item, recordPatient, isAdmin, container.id === "adminAllRecords");
        } catch (error) { notify(error.message, "error"); }
      });
      const remove = document.createElement("button");
      remove.type = "button";
      remove.className = "button-danger";
      remove.textContent = "Delete record";
      remove.addEventListener("click", async () => {
        if (!window.confirm(`Permanently delete "${record.title}"? This cannot be undone.`)) return;
        try {
          await api(`/api/patients/${encodeURIComponent(recordPatient)}/records/${record.id}`, { method: "DELETE" });
          if (container.id === "doctorRecords") await loadDoctorAllRecords();
          else if (container.id === "adminAllRecords") await loadAdminAllRecords();
          else await loadAdminPatientRecords();
          notify("Medical record deleted.", "success");
        } catch (error) { notify(error.message, "error"); }
      });
      row.append(edit, remove);
    } else if (state.role === "PATIENT") {
      const download = document.createElement("button");
      download.type = "button";
      download.className = "button-secondary";
      download.textContent = "Download record";
      download.addEventListener("click", async () => {
        try {
          const item = await api(`/api/patients/${encodeURIComponent(patient)}/records/${record.id}/download`);
          downloadPatientRecord(item);
        } catch (error) { notify(error.message, "error"); }
      });
      row.append(download);
    }
    container.append(row);
  });
}

function updateRecordCount(count, container) {
  const targetId = container.id === "doctorRecords" ? "doctorMetricRecords"
    : container.id === "adminAllRecords" ? "adminMetricRecords"
      : container.id === "adminPatientRecords" ? "adminSelectedPatientRecordCount" : "patientMetricRecords";
  const target = byId(targetId);
  if (target) target.textContent = String(count);
}

async function loadDoctorAllRecords() {
  const records = await api("/api/doctor/records");
  renderRecords(records, byId("doctorRecords"), byId("doctorRecordDetail"), null);
}

async function loadAdminAllRecords() {
  const records = await api("/api/admin/records");
  renderRecords(records, byId("adminAllRecords"), byId("adminAllRecordDetail"), null);
}

function downloadPatientRecord(record) {
  const escape = (value) => String(value ?? "Not provided").replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;").replaceAll('"', "&quot;");
  const fields = [
    ["Record category", recordTypeLabel(record.recordType)], ["Patient", record.patientName],
    ["Patient ID", `#${record.patientId}`], ["Date", formatDate(record.createdAt)],
    ["Diagnosis", record.disease], ["Medicine", record.medicineUsed],
    ["Treatment plan", record.treatmentPlan], ["Encounter", record.encounterType],
    ["Treatment days", record.treatmentDays], ["Clinical details", record.content],
    ["Bill number", record.billNumber], ["Bill amount", record.billAmount]
  ];
  const rows = fields.map(([label, value]) => `<tr><th>${escape(label)}</th><td>${escape(value)}</td></tr>`).join("");
  const html = `<!doctype html><html lang="en"><meta charset="utf-8"><title>${escape(record.title)}</title><style>body{font:16px/1.6 Arial,sans-serif;color:#203247;max-width:850px;margin:40px auto;padding:0 24px}h1{color:#176b67;border-bottom:2px solid #d9ebe7;padding-bottom:12px}table{border-collapse:collapse;width:100%}th,td{text-align:left;vertical-align:top;padding:12px;border-bottom:1px solid #dce5e8;white-space:pre-wrap}th{width:180px;color:#526b77}footer{margin-top:30px;color:#617582;font-size:13px}</style><h1>${escape(record.title)}</h1><table>${rows}</table><footer>Downloaded from Secure EHR.</footer></html>`;
  const url = URL.createObjectURL(new Blob([html], { type: "text/html;charset=utf-8" }));
  const link = document.createElement("a");
  link.href = url;
  link.download = `${String(record.title || "medical-record").replace(/[^a-z0-9-_]+/gi, "-").replace(/^-|-$/g, "") || "medical-record"}.html`;
  document.body.append(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function renderRecordDetail(record, container, context = {}) {
  container.replaceChildren();
  container.classList.add("record-form-detail");
  container.hidden = false;
  addText(container, "h4", "", record.title);
  addText(container, "p", "record-type-badge", `Record category: ${recordTypeLabel(record.recordType)}`);
  addText(container, "p", "record-content", `Patient ID: #${record.patientId}`);
  addText(container, "p", "record-content",
    `Patient: ${record.patientName || "Patient"}${record.patientAge !== null && record.patientAge !== undefined ? ` · Age ${record.patientAge}` : ""}`);
  const fields = document.createElement("div");
  fields.className = "record-detail-fields";
  const addField = (label, value) => {
    if (value === null || value === undefined || value === "") return;
    const field = document.createElement("div");
    field.className = "record-detail-field";
    addText(field, "span", "muted", label);
    addText(field, "strong", "record-value", String(value));
    fields.append(field);
  };
  addField("Patient ID", `#${record.patientId}`);
  addField("Patient", `${record.patientName || "Patient"}${record.patientAge !== null && record.patientAge !== undefined ? ` · Age ${record.patientAge}` : ""}`);
  addField("Visit date", formatDate(record.createdAt));
  addField("Diagnosis", record.disease);
  addField("Medicine used", record.medicineUsed);
  addField("Treatment plan", record.treatmentPlan);
  addField("Encounter", record.encounterType || "OP");
  addField("Treatment days", record.treatmentDays);
  addField("Bill number", record.billNumber);
  addField("Bill amount", record.billAmount);
  if (state.role !== "PATIENT") {
    addField("Mobile", record.patientMobile);
    addField("National ID", record.patientNationalId);
    addField("Clinical details", record.content);
  }
  container.append(fields);
  if (record.disease) addText(container, "p", "record-content", `Disease / diagnosis: ${record.disease}`);
  if (record.medicineUsed) addText(container, "p", "record-content", `Medicine used: ${record.medicineUsed}`);
  if (record.billNumber || record.billAmount !== null && record.billAmount !== undefined) {
    addText(container, "p", "record-content", `Bill: ${record.billNumber || "No bill number"} · Amount: ${record.billAmount ?? "not specified"}`);
  }
  if (state.role === "PATIENT" && record.treatmentDays !== null && record.treatmentDays !== undefined) {
    addText(container, "p", "record-content", `Treatment days: ${record.treatmentDays}`);
  }
  if (state.role !== "PATIENT") {
    if (record.treatmentPlan) addText(container, "p", "record-content", `Treatment plan: ${record.treatmentPlan}`);
    addText(container, "p", "record-content", `Encounter: ${record.encounterType || "OP"} · Treatment days: ${record.treatmentDays ?? "not specified"}`);
    if (record.patientMobile) addText(container, "p", "record-content", `Mobile: ${record.patientMobile}`);
    if (record.patientNationalId) addText(container, "p", "record-content", `National ID: ${record.patientNationalId}`);
    addText(container, "p", "record-content", record.content);
  }
  renderAttachments(record, container, context).catch((error) => notify(error.message, "error"));
}

function openFormDialog(title, fields, onSubmit, submitText = "Save changes") {
  const dialog = byId("editDialog");
  const form = byId("editDialogForm");
  const holder = byId("editDialogFields");
  holder.replaceChildren();
  byId("editDialogTitle").textContent = title;
  byId("editDialogSubmit").textContent = submitText;
  fields.forEach((field) => {
    const label = document.createElement("label");
    label.textContent = field.label;
    const control = field.options ? document.createElement("select")
      : field.multiline ? document.createElement("textarea") : document.createElement("input");
    control.name = field.name;
    control.id = `edit-${field.name}`;
    label.htmlFor = control.id;
    if (control.tagName === "INPUT") control.type = field.type || "text";
    if (field.type === "number") control.step = field.step || "1";
    if (field.maxLength) control.maxLength = field.maxLength;
    if (field.min !== undefined) control.min = String(field.min);
    if (field.max !== undefined) control.max = String(field.max);
    if (field.minLength) control.minLength = field.minLength;
    if (field.required) control.required = true;
    if (field.autocomplete) control.autocomplete = field.autocomplete;
    if (control.tagName === "SELECT") {
      field.options.forEach(([value, name]) => {
        const option = document.createElement("option");
        option.value = value;
        option.textContent = name;
        control.append(option);
      });
      if (field.value !== undefined) control.value = field.value;
    } else {
      control.value = field.value ?? "";
      if (field.multiline) control.rows = field.rows || 3;
    }
    const fieldGroup = document.createElement("div");
    fieldGroup.className = "edit-field";
    if (field.multiline) fieldGroup.classList.add("edit-field-wide");
    fieldGroup.append(label, control);
    if (field.type === "password") {
      const toggle = document.createElement("button");
      toggle.type = "button";
      toggle.className = "password-toggle";
      toggle.textContent = "Show";
      toggle.addEventListener("click", () => {
        const showing = control.type === "text";
        control.type = showing ? "password" : "text";
        toggle.textContent = showing ? "Show" : "Hide";
      });
      fieldGroup.classList.add("password-field");
      fieldGroup.append(toggle);
    }
    holder.append(fieldGroup);
  });
  form.onsubmit = async (event) => {
    event.preventDefault();
    const values = Object.fromEntries(new FormData(form).entries());
    try {
      await onSubmit(values);
      dialog.close();
    } catch (error) {
      notify(error.message, "error");
    }
  };
  dialog.showModal();
}

function openRecordEditor(record, patient, isAdmin, globalAdminList = false) {
  openFormDialog("Edit medical record", [
    { name: "title", label: "Record title", value: record.title, maxLength: 120, required: true },
    { name: "recordType", label: "Record category", value: record.recordType || "GENERAL", options: recordTypeOptions },
    { name: "disease", label: "Disease / diagnosis", value: record.disease, maxLength: 160 },
    { name: "encounterType", label: "Encounter type", value: record.encounterType || "OP",
      options: [["OP", "Outpatient"], ["IP", "Inpatient"]] },
    { name: "treatmentDays", label: "Treatment duration (days)", type: "number", min: 0, max: 3650, value: record.treatmentDays },
    { name: "billNumber", label: "Bill number", value: record.billNumber, maxLength: 80 },
    { name: "billAmount", label: "Bill amount", type: "number", min: 0, step: "0.01", value: record.billAmount },
    { name: "medicineUsed", label: "Medicine used", value: record.medicineUsed, maxLength: 2000, multiline: true },
    { name: "treatmentPlan", label: "Treatment plan", value: record.treatmentPlan, maxLength: 1000, multiline: true },
    { name: "content", label: "Clinical details", value: record.content, multiline: true, required: true, rows: 5 }
  ], async (values) => {
    await api(`/api/patients/${encodeURIComponent(patient)}/records/${record.id}`, {
      method: "PUT",
      body: JSON.stringify({
        title: values.title.trim(), disease: values.disease.trim(),
        recordType: values.recordType,
        medicineUsed: values.medicineUsed.trim(),
        encounterType: values.encounterType,
        treatmentDays: values.treatmentDays === "" ? null : Number(values.treatmentDays),
        billNumber: values.billNumber.trim(),
        billAmount: values.billAmount === "" ? null : Number(values.billAmount),
        treatmentPlan: values.treatmentPlan, content: values.content
      })
    });
    if (isAdmin) {
      if (!globalAdminList) await loadAdminPatientRecords();
      await loadAdminAllRecords();
    } else {
      await loadDoctorAllRecords();
    }
    notify("Medical record updated.", "success");
  });
}

async function renderAttachments(record, container, context) {
  const patient = context.patientId || record.patientId;
  const endpoint = `/api/patients/${encodeURIComponent(patient)}/records/${record.id}/attachments`;
  const headers = {};
  const section = document.createElement("section");
  section.className = "attachments";
  addText(section, "h4", "", "Test papers and attachments");
  const list = document.createElement("div");
  list.className = "list";
  section.append(list);
  const files = await api(endpoint, { headers });
  if (!files.length) showEmpty(list, "No test papers have been uploaded.");
  files.forEach((file) => {
    const row = document.createElement("div");
    row.className = "list-row";
    const details = document.createElement("div");
    addText(details, "strong", "", file.fileName);
    addText(details, "span", "muted", `${file.contentType} · ${(file.sizeBytes / 1024).toFixed(0)} KB · ${formatDate(file.createdAt)}`);
    const download = document.createElement("button");
    download.type = "button";
    download.className = "button-secondary";
    download.textContent = "Download";
    download.addEventListener("click", () => downloadAttachment(file.downloadUrl, file.fileName)
      .catch((error) => notify(error.message, "error")));
    row.append(details, download);
    if (state.role === "ADMIN" || state.role === "DOCTOR") {
      const remove = document.createElement("button");
      remove.type = "button";
      remove.className = "button-danger";
      remove.textContent = "Delete";
      remove.addEventListener("click", async () => {
        if (!window.confirm(`Delete ${file.fileName}?`)) return;
        try {
          await api(`${endpoint}/${file.id}`, { method: "DELETE", headers });
          await refreshAttachmentList(record, section, context);
          notify("Attachment deleted.", "success");
        } catch (error) { notify(error.message, "error"); }
      });
      row.append(remove);
    }
    list.append(row);
  });
  if (state.role === "ADMIN" || state.role === "DOCTOR") {
    const form = document.createElement("form");
    form.className = "attachment-upload";
    const input = document.createElement("input");
    input.type = "file";
    input.accept = ".pdf,.jpg,.jpeg,.png,application/pdf,image/jpeg,image/png";
    input.required = true;
    input.setAttribute("aria-label", "Upload PDF, JPEG, or PNG test paper");
    const submit = document.createElement("button");
    submit.type = "submit";
    submit.textContent = "Upload test paper (max 3 MB)";
    form.append(input, submit);
    form.addEventListener("submit", async (event) => {
      event.preventDefault();
      const file = input.files[0];
      if (!file) return;
      if (file.size > 3 * 1024 * 1024) {
        notify("Each attachment is limited to 3 MB.", "error");
        return;
      }
      const formData = new FormData();
      formData.append("file", file);
      try {
        await api(endpoint, { method: "POST", headers, body: formData });
        await refreshAttachmentList(record, section, context);
        notify("Test paper uploaded and encrypted.", "success");
      } catch (error) { notify(error.message, "error"); }
    });
    section.append(form);
  }
  container.append(section);
}

async function refreshAttachmentList(record, oldSection, context) {
  const parent = oldSection.parentElement;
  oldSection.remove();
  await renderAttachments(record, parent, context);
}

async function downloadAttachment(url, fileName) {
  const response = await fetch(url, { credentials: "same-origin" });
  if (!response.ok) throw new Error(`Download failed (${response.status})`);
  const objectUrl = URL.createObjectURL(await response.blob());
  const link = document.createElement("a");
  link.href = objectUrl;
  link.download = fileName;
  document.body.append(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(objectUrl), 1000);
}

function openAccountEditor(user) {
  openFormDialog("Edit account", [
    { name: "displayName", label: "Display name", value: user.displayName, maxLength: 120, required: true },
    { name: "email", label: "Email", type: "email", value: user.email, required: true },
    ...(user.role === "DOCTOR" ? [{ name: "specialty", label: "Doctor specialty", value: specialtyCode(user.specialty), options: doctorSpecialties }] : []),
    { name: "age", label: "Age", type: "number", min: 0, max: 130, value: user.age },
    { name: "mobileNumber", label: "Mobile number", value: user.mobileNumber, maxLength: 30 },
    { name: "nationalId", label: "National ID", value: user.nationalId, maxLength: 40 },
    { name: "password", label: "New password (leave blank to keep unchanged)", type: "password",
      minLength: 12, maxLength: 72, autocomplete: "new-password" }
  ], async (values) => {
    await api(`/api/admin/users/${user.userId}`, {
      method: "PUT",
      body: JSON.stringify({
        displayName: values.displayName.trim(), email: values.email.trim(),
        age: values.age === "" ? null : Number(values.age),
        mobileNumber: values.mobileNumber, nationalId: values.nationalId,
        password: values.password || null, role: user.role,
        specialty: values.specialty || user.specialty || null
      })
    });
    await loadAdminUsers();
    if (user.role === "DOCTOR") await loadPublicDoctors();
    notify("Account updated.", "success");
  });
}

async function loadAdminUsers() {
  const users = await api("/api/admin/users");
  state.adminUsersCache = users;
  const patients = users.filter((user) => user.role === "PATIENT");
  const doctors = users.filter((user) => user.role === "DOCTOR");
  byId("adminMetricAccounts").textContent = String(users.length);
  byId("adminMetricPatients").textContent = String(patients.length);
  byId("adminMetricDoctors").textContent = String(doctors.filter((user) => user.verified).length);
  byId("adminMetricPending").textContent = String(doctors.filter((user) => !user.verified).length);
  renderAdminUsers();
}

function renderAdminUsers() {
  const allUsers = state.adminUsersCache || [];
  renderAdminUserList(allUsers.filter((user) => user.role === "DOCTOR"), byId("adminDoctors"), "No doctor accounts are registered.");
  renderAdminUserList(allUsers.filter((user) => user.role === "PATIENT"), byId("adminPatients"), "No patient accounts are registered.");
}

function renderAdminUserList(users, container, emptyMessage) {
  container.replaceChildren();
  if (!users.length) {
    showEmpty(container, emptyMessage);
    return;
  }
  users.forEach((user) => {
    const row = document.createElement("div");
    row.className = "list-row";
    const info = document.createElement("div");
    addText(info, "strong", "", user.displayName);
    if (user.role === "DOCTOR") addText(info, "span", "request-type-badge", specialtyLabel(user.specialty));
      addText(info, "span", "muted", `${user.role === "PATIENT" ? "Patient ID" : "Account ID"} #${user.userId} · ${user.email} · ${user.role} · ${user.verified ? "Verified" : "Pending administrator approval"}`);
    if (user.role === "PATIENT") {
      addText(info, "span", "muted", `Age ${user.age ?? "not provided"} · ${user.mobileNumber || "No mobile number"} · ${user.nationalId || "No national ID"}`);
    }
    row.append(info);
    if (user.role !== "ADMIN") {
      const edit = document.createElement("button");
      edit.type = "button";
      edit.className = "button-secondary";
      edit.textContent = "Edit";
      edit.addEventListener("click", () => openAccountEditor(user));
      const remove = document.createElement("button");
      remove.type = "button";
      remove.className = "button-danger";
      remove.textContent = "Delete";
      remove.addEventListener("click", async () => {
        if (!window.confirm(`Permanently delete ${user.displayName}'s account and related records?`)) return;
        try {
          await api(`/api/admin/users/${user.userId}`, { method: "DELETE" });
          await loadAdminUsers();
          await loadAdminAllRecords();
          notify("Account deleted.", "success");
        } catch (error) { notify(error.message, "error"); }
      });
        row.append(edit, remove);
    }
    if (user.role === "PATIENT") {
      const recordsButton = document.createElement("button");
      recordsButton.type = "button";
      recordsButton.className = "button-secondary";
      recordsButton.textContent = "View patient records";
      recordsButton.addEventListener("click", async () => {
        byId("adminPatientId").value = String(user.userId);
        try {
          setAdminView("adminRecordsCard");
          await loadAdminPatientRecords();
          byId("adminRecordsCard").scrollIntoView({ behavior: "smooth", block: "start" });
        } catch (error) { notify(error.message, "error"); }
      });
      row.append(recordsButton);
    }
    if (user.role === "DOCTOR" && !user.verified) {
      const verify = document.createElement("button");
      verify.type = "button";
      verify.textContent = "Verify doctor";
      verify.addEventListener("click", async () => {
        try {
          await api(`/api/admin/doctors/${user.userId}/verify`, { method: "POST" });
          notify(`Verified doctor account ${user.email}.`, "success");
          await loadAdminUsers();
          await loadPublicDoctors();
        } catch (error) {
          notify(error.message, "error");
        }
      });
      row.append(verify);
    }
    container.append(row);
  });
}

async function loadOpRegistrations() {
  const registrations = await api("/api/op/registrations");
  state.opRegistrations = registrations;
  byId("adminMetricOp").textContent = String(registrations.length);
  const container = byId("adminOpRegistrations");
  container.replaceChildren();
  if (!registrations.length) {
    showEmpty(container, "No OP registrations have been submitted.");
    return;
  }
  registrations.forEach((registration) => {
    const row = document.createElement("div");
    row.className = "list-row op-registration-card";
    const info = document.createElement("div");
    addText(info, "strong", "", `${registration.registrationNumber} · ${registration.patientName}`);
    const facts = document.createElement("div");
    facts.className = "record-detail-fields";
    const addFact = (label, value) => {
      const field = document.createElement("div");
      field.className = "record-detail-field";
      addText(field, "span", "muted", label);
      addText(field, "strong", "record-value", value || "Not provided");
      facts.append(field);
    };
    addFact("Doctor", `${registration.doctorName} · ${specialtyLabel(registration.specialty)}`);
    addFact("Appointment", `${registration.requestedDate} at ${registration.requestedTime}`);
    addFact("Status", `${registration.status} · SMS ${registration.smsStatus}`);
    addFact("Patient contact", `Age ${registration.age} · ${registration.mobileNumber}${registration.email ? ` · ${registration.email}` : " · no email"}`);
    addFact("Treatment / symptoms", `${specialtyLabel(registration.treatmentType)} · ${registration.treatmentRequest}`);
    addFact("Registered", formatDate(registration.createdAt));
    if (registration.doctorResponse) addFact("Doctor response", registration.doctorResponse);
    info.append(facts);
    row.append(info);
    container.append(row);
  });
}

function downloadOpRegistrationCsv() {
  const registrations = state.opRegistrations || [];
  if (!registrations.length) {
    notify("There are no OP registrations to download.", "error");
    return;
  }
  const fields = ["registrationNumber", "patientName", "email", "mobileNumber", "age", "doctorName", "specialty", "requestedDate", "requestedTime", "treatmentType", "treatmentRequest", "status", "doctorResponse", "smsStatus", "createdAt", "updatedAt"];
  const quote = (value) => {
    let text = String(value ?? "");
    if (/^[=+@-]/.test(text)) text = `'${text}`;
    return `"${text.replaceAll('"', '""')}"`;
  };
  const rows = [fields.join(","), ...registrations.map((item) => fields.map((field) => quote(
    field === "specialty" ? specialtyLabel(item[field]) : item[field])).join(","))];
  const blob = new Blob(["\uFEFF", rows.join("\r\n")], { type: "text/csv;charset=utf-8" });
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = "op-registrations.csv";
  link.click();
  URL.revokeObjectURL(url);
}

async function loadAdminPatientRecords() {
  const patient = byId("adminPatientId").value.trim();
  if (!patient) throw new Error("Enter a patient account ID.");
  const records = await api(`/api/admin/patients/${encodeURIComponent(patient)}/records`);
  byId("adminSelectedPatientRecordCount").textContent = `${records.length} record${records.length === 1 ? "" : "s"} for patient #${patient}`;
  const container = byId("adminPatientRecords");
  container.replaceChildren();
  byId("adminCreateRecordForm").hidden = false;
  if (!records.length) {
    showEmpty(container, "This patient has no records yet.");
    return;
  }
  records.forEach((record) => {
    const row = document.createElement("div");
    row.className = "list-row record-list-card";
    const info = document.createElement("div");
    addText(info, "strong", "", record.title);
    addText(info, "span", "record-type-badge", recordTypeLabel(record.recordType));
    const facts = document.createElement("div");
    facts.className = "record-detail-fields";
    addFormField(facts, "Patient", `${record.patientName} · Age ${record.patientAge ?? "not provided"}`);
    addFormField(facts, "Patient ID", `#${record.patientId}`);
    addFormField(facts, "Diagnosis", record.disease || "Not specified");
    addFormField(facts, "Visit date", formatDate(record.createdAt));
    info.append(facts);
    row.append(info);
    const read = document.createElement("button");
    read.type = "button";
    read.className = "button-secondary";
    read.textContent = "Details";
    read.addEventListener("click", async () => {
      try {
        const detail = await api(`/api/patients/${encodeURIComponent(patient)}/records/${record.id}`);
        renderRecordDetail(detail, byId("adminRecordDetail"), { patientId: patient });
      } catch (error) { notify(error.message, "error"); }
    });
    const edit = document.createElement("button");
    edit.type = "button";
    edit.className = "button-secondary";
    edit.textContent = "Edit";
    edit.addEventListener("click", async () => {
      try {
        const detail = await api(`/api/patients/${encodeURIComponent(patient)}/records/${record.id}`);
        openRecordEditor(detail, patient, true);
      } catch (error) { notify(error.message, "error"); }
    });
    const remove = document.createElement("button");
    remove.type = "button";
    remove.className = "button-danger";
    remove.textContent = "Delete";
    remove.addEventListener("click", async () => {
      if (!window.confirm(`Permanently delete "${record.title}"?`)) return;
      try {
        await api(`/api/patients/${encodeURIComponent(patient)}/records/${record.id}`, { method: "DELETE" });
        await loadAdminPatientRecords();
        await loadAdminAllRecords();
        notify("Patient record deleted.", "success");
      } catch (error) { notify(error.message, "error"); }
    });
    row.append(edit, remove, read);
    container.append(row);
  });
}

async function loadChain() {
  const chain = await api("/api/chain");
  const status = byId("chainStatus");
  status.textContent = chain.valid
    ? `Chain integrity verified · ${chain.blocks.length} block${chain.blocks.length === 1 ? "" : "s"}`
    : "Chain verification failed. One or more block links or hashes are inconsistent.";
  status.className = `chain-status ${chain.valid ? "success" : "error"}`;

  const container = byId("chainBlocks");
  container.replaceChildren();
  if (!chain.blocks.length) {
    showEmpty(container, "The ledger is empty. Creating a patient record will append a commitment.");
    return;
  }
  [...chain.blocks].reverse().forEach((block) => {
    const row = document.createElement("div");
    row.className = "block-row";
    const meta = document.createElement("div");
    addText(meta, "strong", "", `Block ${block.height} · Record commitment transaction`);
    addText(meta, "span", "muted", `Validator ${block.validatorId} · ${formatDate(block.createdAt)}`);
    const hashes = document.createElement("div");
    hashes.className = "ledger-hashes";
    addText(hashes, "span", "hash", `Transaction: ${block.transactionHash}`);
    addText(hashes, "span", "hash", `Previous block: ${block.previousHash}`);
    addText(hashes, "span", "hash", `Block: ${block.blockHash}`);
    row.append(meta, hashes);
    container.append(row);
  });
}

function formatDate(value) {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}

async function handleSubmit(form, action) {
  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    clearNotice();
    try {
      await action();
    } catch (error) {
      notify(error.message, "error");
    }
  });
}

handleSubmit(byId("loginForm"), async () => {
  const result = await api("/api/auth/login", {
    method: "POST",
    body: JSON.stringify({
      email: byId("loginEmail").value.trim(),
      password: byId("loginPassword").value
    })
  });
  if (state.expectedRole && result.role !== state.expectedRole) {
    await api("/api/auth/logout", { method: "POST" });
    const roleName = result.role === "ADMIN" ? "administrator" : result.role.toLowerCase();
    throw new Error(`This account is registered as ${roleName}. Use the matching sign-in portal.`);
  }
  setSession(result);
  byId("loginPassword").value = "";
  notify("Signed in successfully.", "success");
});

handleSubmit(byId("registerForm"), async () => {
  const result = await api("/api/auth/register", {
    method: "POST",
    body: JSON.stringify({
      displayName: byId("registerName").value.trim(),
      email: byId("registerEmail").value.trim(),
      mobileNumber: byId("registerMobile").value.trim(),
      password: byId("registerPassword").value,
      role: byId("registerRole").value,
      specialty: byId("registerRole").value === "DOCTOR" ? byId("registerSpecialty").value : null,
      age: byId("registerRole").value === "PATIENT" ? Number(byId("registerAge").value) : null,
      nationalId: byId("registerRole").value === "PATIENT" ? byId("registerNationalId").value.trim() : null
    })
  });
  byId("registerPassword").value = "";
  byId("registerMobile").value = "";
  byId("registerNationalId").value = "";
  notify(byId("registerRole").value === "PATIENT"
    ? `Patient account created. You can now sign in${result.userId ? ` with account #${result.userId}` : ""}.`
    : "Doctor account created. Administrator approval is required before sign-in.", "success");
});

handleSubmit(byId("opRegistrationForm"), async () => {
  const email = byId("opEmail").value.trim();
  const localMobile = byId("opMobile").value.replace(/\D/g, "").replace(/^0+/, "");
  if (localMobile.length < 6 || localMobile.length > 14) throw new Error("Enter a valid mobile number with 6 to 14 digits.");
  const result = await api("/api/op/register", {
    method: "POST",
    body: JSON.stringify({
      displayName: byId("opName").value.trim(),
      email: email || null,
      age: Number(byId("opAge").value),
      mobileNumber: `${byId("opCountryCode").value}${localMobile}`,
      doctorId: Number(byId("opDoctorId").value),
      requestedDate: byId("opRequestedDate").value,
      requestedTime: byId("opRequestedTime").value,
      treatmentType: byId("opTreatmentType").value,
      treatmentRequest: byId("opTreatmentRequest").value.trim()
    })
  });
  latestOpRegistration = { ...result, email, patientName: byId("opName").value.trim() };
  latestOpRegistration.mobileNumber = `${byId("opCountryCode").value}${localMobile}`;
  latestOpRegistration.treatmentRequest = byId("opTreatmentRequest").value.trim();
  latestOpRegistration.treatmentType = byId("opTreatmentType").value;
  latestOpRegistration.requestedTime = byId("opRequestedTime").value;
  byId("opRegistrationNumber").textContent = `${result.registrationNumber} · ${result.status}`;
  byId("opRegistrationMessage").textContent = result.message;
  byId("opRegistrationForm").hidden = true;
  byId("opRegistrationResult").hidden = false;
  await byId("opRegistrationForm").reset();
  notify(`OP registration ${result.registrationNumber} created.`, "success");
});

handleSubmit(byId("patientRequestForm"), async () => {
  const type = byId("careRequestType").value;
  const appointmentDate = type === "APPOINTMENT" ? byId("patientRequestedDate").value : "";
  const message = byId("careRequestMessage").value.trim();
  const result = await api(`/api/patients/${patientId()}/requests`, {
    method: "POST",
    body: JSON.stringify({
      type,
      doctorId: Number(byId("careDoctorEmail").value),
      message,
      appointmentDate: appointmentDate || null
    })
  });
  byId("patientRequestForm").reset();
  updatePatientAppointmentFields();
  refreshOpDoctorSelects();
  await loadPatientRequests();
  notify(`${result.type.toLowerCase()} care request sent to Dr. ${result.doctorName}.`, "success");
});

handleSubmit(byId("patientPasswordRequestForm"), async () => {
  const result = await api(`/api/patients/${patientId()}/password-requests`, {
    method: "POST",
    body: JSON.stringify({
      password: byId("patientNewPassword").value,
      message: byId("patientPasswordMessage").value.trim()
    })
  });
  byId("patientPasswordRequestForm").reset();
  await loadPatientRequests();
  notify(`Request #${result.id} sent to an administrator for review.`, "success");
});

handleSubmit(byId("doctorProfileRequestForm"), async () => {
  const result = await api("/api/doctor/profile-requests", {
    method: "POST",
    body: JSON.stringify({
      email: byId("doctorProfileEmail").value.trim(),
      displayName: byId("doctorProfileName").value.trim(),
      age: Number(byId("doctorProfileAge").value),
      mobileNumber: byId("doctorProfileMobile").value.trim(),
      nationalId: byId("doctorProfileNationalId").value.trim(),
      message: byId("doctorProfileMessage").value.trim()
    })
  });
  byId("doctorProfileMessage").value = "";
  notify(`Profile change request #${result.id} sent for administrator review.`, "success");
});

handleSubmit(byId("doctorPasswordRequestForm"), async () => {
  const result = await api("/api/doctor/password-requests", {
    method: "POST",
    body: JSON.stringify({
      password: byId("doctorNewPassword").value,
      message: byId("doctorPasswordMessage").value.trim()
    })
  });
  byId("doctorPasswordRequestForm").reset();
  notify(`Password change request #${result.id} sent for administrator review.`, "success");
});

function openPasswordRequest(patient) {
  openFormDialog("Request patient password change", [
    { name: "password", label: "Requested new password", type: "password",
      minLength: 12, maxLength: 72, autocomplete: "new-password", required: true },
    { name: "message", label: "Reason for request", multiline: true, maxLength: 1200 }
  ], async (values) => {
    await api(`/api/doctor/patients/${encodeURIComponent(patient)}/password-requests`, {
      method: "POST",
      body: JSON.stringify({ password: values.password, message: values.message })
    });
    notify("Patient password change request sent to an administrator.", "success");
  }, "Send request");
}

document.querySelectorAll(".sidebar-logout").forEach((button) => button.addEventListener("click", async () => {
  try { await api("/api/auth/logout", { method: "POST" }); }
  catch (error) { notify(error.message, "error"); }
  clearSession();
  notify("Signed out. Clear browser storage after using a shared device.", "success");
}));

handleSubmit(byId("doctorCreateRecordForm"), async () => {
  const patientIdValue = byId("doctorRecordPatientId").value.trim();
  const result = await api(`/api/patients/${encodeURIComponent(patientIdValue)}/records`, {
    method: "POST",
    body: JSON.stringify({
      title: byId("doctorRecordTitle").value.trim(),
      recordType: byId("doctorRecordType").value,
      disease: byId("doctorDisease").value.trim(),
      medicineUsed: byId("doctorMedicineUsed").value.trim(),
      treatmentPlan: byId("doctorTreatmentPlan").value.trim(),
      content: byId("doctorRecordContent").value,
      encounterType: byId("doctorEncounterType").value,
      treatmentDays: byId("doctorTreatmentDays").value === "" ? null : Number(byId("doctorTreatmentDays").value),
      billNumber: byId("doctorBillNumber").value.trim(),
      billAmount: byId("doctorBillAmount").value === "" ? null : Number(byId("doctorBillAmount").value),
    })
  });
  byId("doctorCreateRecordForm").reset();
  byId("doctorRecordPatientId").value = patientIdValue;
  await loadDoctorAllRecords();
  notify(`Clinical record #${result.id} created.`, "success");
});

handleSubmit(byId("adminCreateForm"), async () => {
  const result = await api("/api/admin/users", {
    method: "POST",
    body: JSON.stringify({
      displayName: byId("adminDisplayName").value.trim(),
      email: byId("adminEmail").value.trim(),
      password: byId("adminPassword").value,
      role: byId("adminRole").value,
      specialty: byId("adminSpecialty").value
    })
  });
  byId("adminCreateForm").reset();
  await loadAdminUsers();
  await loadPublicDoctors();
  notify(`Created verified ${result.role.toLowerCase()} account ${result.email}. Its specialty is now available for OP routing.`, "success");
});

handleSubmit(byId("adminPatientLookupForm"), async () => {
  await loadAdminPatientRecords();
  notify("Patient records loaded.", "success");
});

handleSubmit(byId("adminCreateRecordForm"), async () => {
  const patient = byId("adminPatientId").value.trim();
  const result = await api(`/api/admin/patients/${encodeURIComponent(patient)}/records`, {
    method: "POST",
    body: JSON.stringify({
      title: byId("adminRecordTitle").value.trim(),
      recordType: byId("adminRecordType").value,
      disease: byId("adminRecordDisease").value.trim(),
      medicineUsed: byId("adminMedicineUsed").value.trim(),
      treatmentPlan: byId("adminRecordPlan").value.trim(),
      content: byId("adminRecordContent").value,
      encounterType: byId("adminEncounterType").value,
      treatmentDays: byId("adminTreatmentDays").value === "" ? null : Number(byId("adminTreatmentDays").value),
      billNumber: byId("adminBillNumber").value.trim(),
      billAmount: byId("adminBillAmount").value === "" ? null : Number(byId("adminBillAmount").value),
    })
  });
  byId("adminCreateRecordForm").reset();
  await loadAdminPatientRecords();
  await loadAdminAllRecords();
  await loadChain();
  notify(`Record #${result.id} added to the patient profile.`, "success");
});

handleSubmit(byId("doctorCreatePatientForm"), async () => {
  const result = await api("/api/doctor/patients", {
    method: "POST",
    body: JSON.stringify({
      displayName: byId("doctorPatientName").value.trim(),
      email: byId("doctorPatientEmail").value.trim(),
      password: byId("doctorPatientPassword").value,
      age: Number(byId("doctorPatientAge").value),
      mobileNumber: byId("doctorPatientMobile").value.trim(),
      nationalId: byId("doctorPatientNationalId").value.trim()
    })
  });
  byId("doctorCreatePatientForm").reset();
  notify(`Created patient account ${result.email}. Patient ID: ${result.userId}. The patient can now sign in.`, "success");
});

byId("refreshRecords").addEventListener("click", () => loadPatientRecords().then(() => notify("Records refreshed.", "success")).catch((error) => notify(error.message, "error")));
byId("refreshDoctorRecords").addEventListener("click", () => loadDoctorAllRecords().then(() => notify("All records refreshed.", "success")).catch((error) => notify(error.message, "error")));
byId("refreshAdminAllRecords").addEventListener("click", () => loadAdminAllRecords().then(() => notify("All records refreshed.", "success")).catch((error) => notify(error.message, "error")));
byId("refreshUsers").addEventListener("click", () => loadAdminUsers().then(() => notify("Accounts refreshed.", "success")).catch((error) => notify(error.message, "error")));
byId("refreshChain").addEventListener("click", () => loadChain().then(() => notify("Ledger verification complete.", "success")).catch((error) => notify(error.message, "error")));
byId("refreshPatientRequests").addEventListener("click", () => loadPatientRequests().then(() => notify("Care requests refreshed.", "success")).catch((error) => notify(error.message, "error")));
byId("refreshDoctorRequests").addEventListener("click", () => loadDoctorRequests().then(() => notify("Patient requests refreshed.", "success")).catch((error) => notify(error.message, "error")));
byId("refreshDeletionRequests").addEventListener("click", () => loadAdminDeletionRequests().then(() => notify("Deletion requests refreshed.", "success")).catch((error) => notify(error.message, "error")));
byId("refreshAdminRequests").addEventListener("click", () => loadAdminRequests().then(() => notify("Administrator requests refreshed.", "success")).catch((error) => notify(error.message, "error")));
byId("editDialogClose").addEventListener("click", () => byId("editDialog").close());

// Local, fixed guidance only. Patient questions are not transmitted or interpreted as clinical advice.
byId("patientHelpForm").addEventListener("submit", (event) => {
  event.preventDefault();
  const question = byId("patientHelpQuestion").value.trim().toLowerCase();
  const answer = byId("patientHelpAnswer");
  let message;
  if (/chest pain|can't breathe|cannot breathe|difficulty breathing|unconscious|overdose|suicid|emergency/.test(question)) {
    message = "This portal cannot help with emergencies. Contact your local emergency services or go to the nearest emergency department now.";
  } else if (/symptom|diagnos|medicine|medication|dose|dosage|treatment|pain|rash|fever|pregnan|medical|health/.test(question)) {
    message = "I can only help with using this portal, not medical questions. Please contact your doctor or local health service for advice about symptoms, medicines, or treatment.";
  } else if (/revoke|permission|access|grant/.test(question)) {
    message = "Verified clinic doctors can review records in this shared clinic workspace. Contact your clinic administrator if you have questions about provider verification.";
  } else if (/request|message|contact|help/.test(question)) {
    message = "Contact your clinic directly for care requests. Existing requests remain visible in the Care requests section.";
  } else if (/record|document|file|visit|history/.test(question)) {
    message = "Your records appear under Medical records. Choose Download record to save the complete document.";
  } else if (/password|account|profile|email|name/.test(question)) {
    message = "For account changes, use the account security section to submit a password request, or contact your clinic administrator for profile help.";
  } else {
    message = "I can help with portal navigation, account access, records, and care requests. Please contact your clinic for anything else.";
  }
  answer.textContent = message;
  answer.hidden = false;
});

function showAuthPanel(panel, portal = "") {
  document.body.classList.remove("home-view");
  document.body.classList.add("auth-view");
  byId("homeDashboard").hidden = true;
  byId("workspace").hidden = true;
  byId("authPanel").hidden = false;
  byId("navAbout").hidden = true;
  byId("navExplore").hidden = false;
  byId("navDashboard").hidden = true;
  byId("signinPanel").hidden = panel !== "signin";
  byId("signupPanel").hidden = panel !== "signup";
  state.expectedRole = panel === "signin"
    ? ({ Patient: "PATIENT", Doctor: "DOCTOR", Administrator: "ADMIN" }[portal] || "")
    : "";
  byId("adminSigninHint").hidden = state.expectedRole !== "ADMIN";
  if (panel === "signin") {
    byId("signinHeading").textContent = portal ? `${portal} sign in` : "Sign in";
    byId("signinIntro").textContent = portal
      ? `Sign in with your registered ${portal.toLowerCase()} account. Access is based on your verified role.`
      : "Use your registered email and password. Your account role determines your access.";
    byId("loginSubmit").textContent = portal ? `Continue to ${portal} portal` : "Sign in to your account";
  } else {
    byId("registerRole").value = "PATIENT";
    updateSignupFields();
  }
  window.scrollTo({ top: 0, behavior: "smooth" });
}

function updateSignupFields() {
  const patient = byId("registerRole").value === "PATIENT";
  byId("patientSignupFields").hidden = !patient;
  byId("doctorSignupFields").hidden = patient;
  byId("registerAge").required = patient;
  byId("registerSpecialty").required = !patient;
  byId("registerSubmit").textContent = patient ? "Create patient account" : "Create doctor account";
  byId("signupRoleHint").textContent = patient
    ? "Patient accounts can sign in immediately. Your profile information can be updated from your account."
    : "Doctor accounts require administrator approval before sign-in.";
}

byId("registerRole").addEventListener("change", updateSignupFields);

byId("homeSignup").addEventListener("click", () => showAuthPanel("signup"));
byId("navAbout").addEventListener("click", () => byId("aboutHeading").scrollIntoView({ behavior: "smooth", block: "center" }));
byId("navExplore").addEventListener("click", () => showAuthPanel("signin"));
byId("exploreOpButton").addEventListener("click", () => byId("opRegistrationSection").scrollIntoView({ behavior: "smooth", block: "start" }));
byId("navDashboard").addEventListener("click", () => showAuthPanel("signin"));
byId("navSignup").addEventListener("click", () => showAuthPanel("signup"));
byId("homeSignin").addEventListener("click", () => showAuthPanel("signin"));
byId("navSignin").addEventListener("click", () => showAuthPanel("signin"));
byId("signinCreateAccount").addEventListener("click", () => showAuthPanel("signup"));
byId("signupSignin").addEventListener("click", () => showAuthPanel("signin"));
document.querySelectorAll("[data-portal-login]").forEach((button) => {
  button.addEventListener("click", () => showAuthPanel("signin", button.dataset.portalLogin));
});
byId("navHome").addEventListener("click", () => {
  byId("authPanel").hidden = true;
  byId("workspace").hidden = true;
  byId("homeDashboard").hidden = false;
  byId("navAbout").hidden = false;
  byId("navExplore").hidden = false;
  byId("navDashboard").hidden = false;
  document.body.classList.remove("auth-view", "workspace-view");
  document.body.classList.add("home-view");
  window.scrollTo({ top: 0, behavior: "smooth" });
});
byId("navProfile").addEventListener("click", () => {
  byId("homeDashboard").hidden = true;
  byId("authPanel").hidden = true;
  byId("workspace").hidden = false;
  document.body.classList.remove("home-view", "auth-view");
  document.body.classList.add("workspace-view");
  if (state.role === "PATIENT" || state.role === "DOCTOR") setWorkspaceView("profile");
  else byId("profilePanel").scrollIntoView({ behavior: "smooth" });
});
document.querySelectorAll("[data-workspace-view]").forEach((button) => {
  button.addEventListener("click", () => setWorkspaceView(button.dataset.workspaceView));
});
document.querySelectorAll("[data-admin-scroll]").forEach((button) => {
  button.addEventListener("click", () => {
    if (state.role === "ADMIN") {
      const target = button.dataset.adminScroll;
      setAdminView(target === "adminMetrics" ? "overview" : target);
      const titles = {
        adminMetrics: "Clinic overview",
        adminUsersCard: "Doctor and patient accounts",
        adminCreateAccountCard: "Create a doctor account",
        adminRecordsCard: "Patient records",
        adminRequestsCard: "Account requests",
        adminOpCard: "OP registrations"
      };
      byId("adminDashboardTitle").textContent = titles[target] || "Clinic overview";
      document.querySelectorAll("[data-admin-scroll]").forEach((item) => {
        const active = item === button;
        item.classList.toggle("is-active", active);
        if (active) item.setAttribute("aria-current", "page");
        else item.removeAttribute("aria-current");
      });
      byId(target).scrollIntoView({ behavior: "smooth", block: "start" });
    }
  });
});
function selectAdminAccountTab(role) {
  const doctorsSelected = role === "DOCTOR";
  byId("adminDoctorsPanel").hidden = !doctorsSelected;
  byId("adminPatientsPanel").hidden = doctorsSelected;
  byId("showAdminDoctors").classList.toggle("is-active", doctorsSelected);
  byId("showAdminPatients").classList.toggle("is-active", !doctorsSelected);
  byId("showAdminDoctors").setAttribute("aria-selected", String(doctorsSelected));
  byId("showAdminPatients").setAttribute("aria-selected", String(!doctorsSelected));
}
byId("showAdminDoctors").addEventListener("click", () => selectAdminAccountTab("DOCTOR"));
byId("showAdminPatients").addEventListener("click", () => selectAdminAccountTab("PATIENT"));
function updatePatientAppointmentFields() {
  const show = byId("careRequestType").value === "APPOINTMENT";
  byId("patientAppointmentFields").hidden = !show;
  byId("patientRequestedDate").required = show;
}

const minAppointmentDate = new Date().toISOString().slice(0, 10);
byId("opRequestedDate").min = minAppointmentDate;
byId("patientRequestedDate").min = minAppointmentDate;
byId("opTreatmentType").addEventListener("change", refreshOpDoctorSelects);
byId("patientDoctorSpecialty").addEventListener("change", refreshOpDoctorSelects);
byId("careRequestType").addEventListener("change", updatePatientAppointmentFields);
updatePatientAppointmentFields();
// Doctor account specialty choices are static account data; do not wait for the OP directory API.
populateSpecialtySelect(byId("registerSpecialty"));
populateSpecialtySelect(byId("adminSpecialty"));
populateOpTreatmentTypes();
refreshOpDoctorSelects();

byId("downloadOpSlip").addEventListener("click", () => {
  if (!latestOpRegistration) return;
  const slip = [
    "Outpatient registration confirmation",
    `OP registration: ${latestOpRegistration.registrationNumber}`,
    `Patient: ${latestOpRegistration.patientName}`,
    `Mobile: ${latestOpRegistration.mobileNumber}`,
    ...(latestOpRegistration.email ? [`Email: ${latestOpRegistration.email}`] : []),
    `Doctor: ${latestOpRegistration.doctorName} (${specialtyLabel(latestOpRegistration.specialty)})`,
    `Preferred date: ${latestOpRegistration.requestedDate}`,
    `Preferred time: ${latestOpRegistration.requestedTime}`,
    `Treatment type: ${specialtyLabel(latestOpRegistration.treatmentType)}`,
    `Reason: ${latestOpRegistration.treatmentRequest}`,
    `Appointment status: ${latestOpRegistration.status}`
  ].join("\r\n");
  const url = URL.createObjectURL(new Blob([slip], { type: "text/plain;charset=utf-8" }));
  const link = document.createElement("a");
  link.href = url;
  link.download = `${latestOpRegistration.registrationNumber}.txt`;
  link.click();
  URL.revokeObjectURL(url);
});
byId("opRegisterAnother").addEventListener("click", () => {
  byId("opRegistrationResult").hidden = true;
  byId("opRegistrationForm").hidden = false;
  byId("opRegistrationForm").reset();
  byId("opCountryCode").value = "+91";
  window.scrollTo({ top: byId("opRegistrationSection").offsetTop, behavior: "smooth" });
});
byId("refreshOpRegistrations").addEventListener("click", () => loadOpRegistrations()
  .then(() => notify("OP registrations refreshed.", "success"))
  .catch((error) => notify(error.message, "error")));
byId("downloadOpRegistrations").addEventListener("click", downloadOpRegistrationCsv);
byId("refreshDoctorOpRequests").addEventListener("click", () => loadDoctorRequests()
  .then(() => notify("OP requests refreshed.", "success"))
  .catch((error) => notify(error.message, "error")));

document.querySelectorAll(".password-toggle").forEach((toggle) => {
  toggle.addEventListener("click", () => {
    const input = byId(toggle.dataset.passwordTarget);
    const showing = input.type === "text";
    input.type = showing ? "password" : "text";
    toggle.textContent = showing ? "Show" : "Hide";
    toggle.setAttribute("aria-label", `${showing ? "Show" : "Hide"} password`);
  });
});

async function restoreSession() {
  try {
    await fetch("/api/auth/csrf", { credentials: "same-origin" });
    const profile = await api("/api/auth/profile");
    setSession({ userId: profile.userId, role: profile.role, displayName: profile.displayName });
  } catch {
    clearSession();
  }
}

loadPublicDoctors().catch((error) => notify(`Doctor directory unavailable: ${error.message}`, "error"));
restoreSession();
