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
  ["doctorPatientId"].forEach((id) => {
    const field = byId(id);
    if (field) field.value = "";
  });
  byId("doctorEditPatient").hidden = true;
  ["patientRecords", "patientGrants", "doctorRecords", "adminUsers",
    "recordDetail", "doctorRecordDetail", "chainBlocks", "patientRequests",
    "doctorRequests", "adminDeletionRequests", "adminRequests", "adminPatientRecords",
    "adminDoctorGrants"].forEach((id) => byId(id)?.replaceChildren());
  byId("feedback").textContent = "";
  byId("feedback").hidden = true;
  byId("adminDoctorGrantForm").hidden = true;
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
    roleSpace.querySelector(".role-main").prepend(byId("profilePanel"));
  } else {
    byId("workspace").insertBefore(byId("profilePanel"), byId("patientSpace"));
    document.querySelectorAll("[data-profile-basics]").forEach((item) => { item.hidden = false; });
  }
  if (!signedIn) return;

  byId("welcomeTitle").textContent = `Welcome${state.displayName ? `, ${state.displayName}` : ""}`;
  byId("identity").textContent = `${state.role} · Account #${state.userId}`;
  if (state.role === "PATIENT") {
    byId("patientSidebarAccount").textContent = `#${state.userId}`;
    byId("patientMetricId").textContent = `#${state.userId}`;
    setWorkspaceView("profile");
    loadPatientData().catch((error) => notify(error.message, "error"));
  } else if (state.role === "DOCTOR") {
    byId("doctorSidebarAccount").textContent = `#${state.userId}`;
    byId("doctorMetricId").textContent = `#${state.userId}`;
    setWorkspaceView("profile");
    loadDoctorRequests().catch((error) => notify(error.message, "error"));
  } else if (state.role === "ADMIN") {
    setAdminView("overview");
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
    panel.hidden = view === "overview"
      ? !["adminMetrics", "adminOpCard"].includes(panel.id)
      : panel.id !== view && !(view === "adminRequestsCard" && panel.id === "adminDeletionCard");
  });
}

function setWorkspaceView(view) {
  if (state.role !== "PATIENT" && state.role !== "DOCTOR") return;
  state.workspaceView = view;
  const roleSpace = byId(state.role === "PATIENT" ? "patientSpace" : "doctorSpace");
  roleSpace.querySelectorAll("[data-view-panel]").forEach((panel) => {
    panel.hidden = panel.dataset.viewPanel !== view;
  });
  roleSpace.querySelectorAll(".dashboard-grid:not([data-view-panel])").forEach((grid) => {
    grid.hidden = Array.from(grid.children).every((child) => child.hidden);
  });
  const isRecordsView = state.role === "PATIENT" && view === "records";
  byId("profilePanel").hidden = view !== "profile" && !isRecordsView;
  byId("patientRecordProfile").hidden = !isRecordsView;
  roleSpace.querySelectorAll("[data-workspace-view]").forEach((button) => {
    const active = button.dataset.workspaceView === view;
    button.classList.toggle("is-active", active);
    if (active) button.setAttribute("aria-current", "page");
    else button.removeAttribute("aria-current");
  });
  document.querySelectorAll("[data-profile-basics]").forEach((item) => {
    item.hidden = isRecordsView;
  });
  const labels = {
    profile: "My profile",
    dashboard: "Dashboard",
    records: "Medical records",
    requests: "Care requests",
    permissions: "Access permissions",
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

function patientId() {
  if (state.role !== "PATIENT" || !state.userId) {
    throw new Error("Sign in with a patient account to manage your records and permissions.");
  }
  return encodeURIComponent(state.userId);
}

async function loadPatientData() {
  await Promise.all([loadPatientRecords(), loadGrants(), loadPatientRequests()]);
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
    DIAGNOSIS: "Diagnosis",
    PRESCRIPTION: "Prescription",
    LAB_RESULT: "Lab result",
    IMAGING: "Imaging",
    DISCHARGE_SUMMARY: "Discharge summary"
  };
  return labels[type] || labels.GENERAL;
}

const recordTypeOptions = [
  ["VISIT_NOTE", "Visit note"], ["DIAGNOSIS", "Diagnosis"],
  ["PRESCRIPTION", "Prescription"], ["LAB_RESULT", "Lab result"],
  ["IMAGING", "Imaging"], ["DISCHARGE_SUMMARY", "Discharge summary"],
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
    showEmpty(container, "No medical records have been added to your profile yet.");
    return;
  }
  records.forEach((record) => {
    const row = document.createElement("div");
    row.className = "list-row";
    const summary = document.createElement("div");
    addText(summary, "strong", "", record.title);
    addText(summary, "span", "record-type-badge", recordTypeLabel(record.recordType));
    const patientDetails = [`${record.patientName || "Patient"}${record.patientAge !== null && record.patientAge !== undefined ? ` · Age ${record.patientAge}` : ""}`,
      record.disease || "Diagnosis not specified", `Patient ID #${record.patientId}`];
    addText(summary, "span", "muted", patientDetails.join(" · "));
    const read = document.createElement("button");
    read.type = "button";
    read.className = "button-secondary";
    read.textContent = "Read record";
    read.addEventListener("click", async () => {
      try {
        const item = await api(`/api/patients/${encodeURIComponent(patient)}/records/${record.id}`);
        renderRecordDetail(item, detail, { patientId: patient });
        clearNotice();
      } catch (error) {
        notify(error.message, "error");
      }
    });
    row.append(summary, read);
    if (state.role === "DOCTOR") {
      const edit = document.createElement("button");
      edit.type = "button";
      edit.className = "button-secondary";
      edit.textContent = "Edit record";
      edit.addEventListener("click", async () => {
        try {
          const item = await api(`/api/patients/${encodeURIComponent(patient)}/records/${record.id}`);
          openRecordEditor(item, patient, false);
        } catch (error) { notify(error.message, "error"); }
      });
      const requestDelete = document.createElement("button");
      requestDelete.type = "button";
      requestDelete.className = "button-secondary";
      requestDelete.textContent = "Request deletion";
      requestDelete.addEventListener("click", async () => {
        if (!window.confirm(`Send an administrator a request to delete "${record.title}"?`)) return;
        try {
          await api(`/api/patients/${encodeURIComponent(patient)}/records/${record.id}/deletion-requests`, {
            method: "POST",
          });
          notify("Deletion request sent to an administrator.", "success");
        } catch (error) { notify(error.message, "error"); }
      });
      const requestPassword = document.createElement("button");
      requestPassword.type = "button";
      requestPassword.className = "button-secondary";
      requestPassword.textContent = "Request patient password change";
      requestPassword.addEventListener("click", () => openPasswordRequest(patient));
      row.append(edit, requestDelete, requestPassword);
    }
    container.append(row);
  });
}

function renderRecordDetail(record, container, context = {}) {
  container.replaceChildren();
  container.hidden = false;
  addText(container, "h4", "", record.title);
  addText(container, "p", "record-type-badge", `Record category: ${recordTypeLabel(record.recordType)}`);
  addText(container, "p", "record-content", `Patient ID: #${record.patientId}`);
  addText(container, "p", "record-content",
    `Patient: ${record.patientName || "Patient"}${record.patientAge !== null && record.patientAge !== undefined ? ` · Age ${record.patientAge}` : ""}`);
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

function openRecordEditor(record, patient, isAdmin) {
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
      await loadAdminPatientRecords();
    } else {
      const records = await api(`/api/patients/${encodeURIComponent(patient)}/records`);
      renderRecords(records, byId("doctorRecords"), byId("doctorRecordDetail"), patient);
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

async function loadGrants() {
  const grants = await api(`/api/patients/${patientId()}/grants`);
  byId("patientMetricDoctors").textContent = String(grants.filter((grant) =>
    !grant.revokedAt && new Date(grant.expiresAt).getTime() > Date.now() && grant.source !== "LEGACY").length);
  const container = byId("patientGrants");
  container.replaceChildren();
  if (!grants.length) {
    showEmpty(container, "No doctor access grants are listed for this patient.");
    return;
  }
  grants.forEach((grant) => {
    const row = document.createElement("div");
    row.className = "list-row";
    const info = document.createElement("div");
    addText(info, "strong", "", grant.doctorEmail);
    const revoked = Boolean(grant.revokedAt);
    const expired = new Date(grant.expiresAt).getTime() <= Date.now();
    const legacy = grant.source === "LEGACY";
    const status = revoked ? "Revoked" : expired ? "Expired" : legacy ? "Inactive; request administrator reauthorization" : "Active";
    addText(info, "span", "muted", `Grant #${grant.id} · ${status} · expires ${formatDate(grant.expiresAt)}`);
    row.append(info);
    if (!revoked && !expired) {
      const revoke = document.createElement("button");
      revoke.type = "button";
      revoke.className = "button-danger";
      revoke.textContent = "Revoke";
      revoke.addEventListener("click", async () => {
        if (!window.confirm(`Revoke access for ${grant.doctorEmail}?`)) return;
        try {
          await api(`/api/patients/${patientId()}/grants/${grant.id}`, { method: "DELETE" });
          notify("Doctor access has been revoked.", "success");
          await loadGrants();
        } catch (error) {
          notify(error.message, "error");
        }
      });
      row.append(revoke);
    }
    container.append(row);
  });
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
  const doctorSelect = byId("adminDoctorEmail");
  const currentDoctor = doctorSelect.value;
  doctorSelect.replaceChildren();
  doctors.filter((doctor) => doctor.verified).forEach((doctor) => {
    const option = document.createElement("option");
    option.value = doctor.email;
    option.textContent = `${doctor.displayName} · ${specialtyLabel(doctor.specialty)} · ${doctor.email}`;
    doctorSelect.append(option);
  });
  if (Array.from(doctorSelect.options).some((option) => option.value === currentDoctor)) doctorSelect.value = currentDoctor;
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
          await loadAdminPatientRecords();
          byId("adminPatientRecords").scrollIntoView({ behavior: "smooth", block: "center" });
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
    row.className = "list-row";
    const info = document.createElement("div");
    addText(info, "strong", "", `${registration.registrationNumber} · ${registration.patientName}`);
    addText(info, "span", "muted", `${registration.doctorName} (${specialtyLabel(registration.specialty)}) · ${registration.requestedDate} at ${registration.requestedTime} · ${registration.status} · SMS ${registration.smsStatus} · Created ${formatDate(registration.createdAt)}`);
    addText(info, "span", "muted", `Age ${registration.age} · ${registration.mobileNumber}${registration.email ? ` · ${registration.email}` : " · no email"}`);
    addText(info, "span", "muted", `${specialtyLabel(registration.treatmentType)} · Symptoms: ${registration.treatmentRequest}`);
    if (registration.doctorResponse) addText(info, "span", "muted", `Doctor response: ${registration.doctorResponse}`);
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
  const container = byId("adminPatientRecords");
  container.replaceChildren();
  byId("adminCreateRecordForm").hidden = false;
  byId("adminDoctorGrantForm").hidden = false;
  await loadAdminDoctorGrants();
  if (!records.length) {
    showEmpty(container, "This patient has no records yet.");
    return;
  }
  records.forEach((record) => {
    const row = document.createElement("div");
    row.className = "list-row";
    const info = document.createElement("div");
    addText(info, "strong", "", record.title);
    addText(info, "span", "record-type-badge", recordTypeLabel(record.recordType));
    addText(info, "span", "muted", `Patient ID #${record.patientId} · ${record.patientName} · Age ${record.patientAge ?? "not provided"} · ${record.disease || "Diagnosis not specified"}`);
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
        notify("Patient record deleted.", "success");
      } catch (error) { notify(error.message, "error"); }
    });
    row.append(edit, remove, read);
    container.append(row);
  });
}

async function loadAdminDoctorGrants() {
  const patient = byId("adminPatientId").value.trim();
  const grants = await api(`/api/admin/patients/${encodeURIComponent(patient)}/grants`);
  const container = byId("adminDoctorGrants");
  container.replaceChildren();
  if (!grants.length) {
    showEmpty(container, "No doctor access has been granted for this patient.");
    return;
  }
  grants.forEach((grant) => {
    const row = document.createElement("div");
    row.className = "list-row";
    const info = document.createElement("div");
    const revoked = Boolean(grant.revokedAt);
    const expired = new Date(grant.expiresAt).getTime() <= Date.now();
    const active = !revoked && !expired;
    addText(info, "strong", "", grant.doctorEmail);
    const source = grant.source === "ADMINISTRATOR" ? "Administrator grant"
      : grant.source === "CREATOR_DOCTOR" ? "Created-patient access" : "Legacy grant";
    const inactive = grant.source === "LEGACY";
    addText(info, "span", "muted",
      `Grant #${grant.grantId} · ${source} · ${revoked ? "Revoked" : expired ? "Expired" : inactive ? "Inactive; reauthorization required" : "Active"} · expires ${formatDate(grant.expiresAt)}`);
    row.append(info);
    if (active) {
      const revoke = document.createElement("button");
      revoke.type = "button";
      revoke.className = "button-danger";
      revoke.textContent = "Revoke";
      revoke.addEventListener("click", async () => {
        if (!window.confirm(`Revoke patient #${patient} access for ${grant.doctorEmail}?`)) return;
        try {
          await api(`/api/admin/patients/${encodeURIComponent(patient)}/grants/${grant.grantId}`,
            { method: "DELETE" });
          await loadAdminDoctorGrants();
          notify("Doctor access revoked.", "success");
        } catch (error) {
          notify(error.message, "error");
        }
      });
      row.append(revoke);
    }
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
      specialty: byId("registerSpecialty").value
    })
  });
  byId("registerPassword").value = "";
  byId("registerMobile").value = "";
  notify("Doctor account created. Administrator approval is required before sign-in.", "success");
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
      grantDoctorAccess: type === "APPOINTMENT" && byId("patientDoctorConsent").checked,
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

handleSubmit(byId("doctorLookupForm"), async () => {
  const patient = byId("doctorPatientId").value.trim();
  const records = await api(`/api/patients/${encodeURIComponent(patient)}/records`);
  byId("doctorRecordPatientId").value = patient;
  byId("doctorEditPatient").hidden = false;
  renderRecords(records, byId("doctorRecords"), byId("doctorRecordDetail"), patient);
  notify(`${records.length} authorized record${records.length === 1 ? "" : "s"} loaded.`, "success");
});

byId("doctorEditPatient").addEventListener("click", async () => {
  const patient = byId("doctorPatientId").value.trim();
  try {
    const profile = await api(`/api/doctor/patients/${encodeURIComponent(patient)}`);
    openFormDialog("Edit authorized patient details", [
      { name: "displayName", label: "Patient name", value: profile.displayName, maxLength: 120, required: true },
      { name: "age", label: "Age", type: "number", min: 0, max: 130, value: profile.age, required: true },
      { name: "mobileNumber", label: "Mobile number", value: profile.mobileNumber, maxLength: 30 },
      { name: "nationalId", label: "National ID", value: profile.nationalId, maxLength: 40 }
    ], async (values) => {
      await api(`/api/doctor/patients/${encodeURIComponent(patient)}`, {
        method: "PUT",
        body: JSON.stringify({
          displayName: values.displayName.trim(), age: Number(values.age),
          mobileNumber: values.mobileNumber, nationalId: values.nationalId
        })
      });
      notify("Patient details updated.", "success");
      const records = await api(`/api/patients/${encodeURIComponent(patient)}/records`);
      renderRecords(records, byId("doctorRecords"), byId("doctorRecordDetail"), patient);
    });
  } catch (error) { notify(error.message, "error"); }
});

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
  const records = await api(`/api/patients/${encodeURIComponent(patientIdValue)}/records`);
  renderRecords(records, byId("doctorRecords"), byId("doctorRecordDetail"), patientIdValue);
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

handleSubmit(byId("adminDoctorGrantForm"), async () => {
  const patient = byId("adminPatientId").value.trim();
  const grant = await api(`/api/admin/patients/${encodeURIComponent(patient)}/grants`, {
    method: "POST",
    body: JSON.stringify({
      doctorEmail: byId("adminDoctorEmail").value.trim(),
      durationHours: Number(byId("adminGrantDuration").value)
    })
  });
  byId("adminDoctorGrantForm").reset();
  await loadAdminDoctorGrants();
  notify(`Granted ${grant.doctorEmail} access to patient #${patient} until ${formatDate(grant.expiresAt)}.`, "success");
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
byId("refreshGrants").addEventListener("click", () => loadGrants().then(() => notify("Permissions refreshed.", "success")).catch((error) => notify(error.message, "error")));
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
    message = "Open Doctor permissions in your patient workspace, review the listed grants, and use Revoke beside an active grant. If the doctor you need is not listed, contact your clinic administrator.";
  } else if (/request|message|contact|help/.test(question)) {
    message = "Use Request care from your doctor to choose a request type, enter your doctor's registered email, and send a message. You can follow its status under Your requests.";
  } else if (/record|document|file|visit|history/.test(question)) {
    message = "Your available record summaries appear under My medical records in Profile details. Select a record to see its available details or documents.";
  } else if (/password|account|profile|email|name/.test(question)) {
    message = "For account changes, use the account security section to submit a password request, or contact your clinic administrator for profile help.";
  } else {
    message = "I can help with portal navigation, account access, records, permissions, and care requests. Please contact your clinic for anything else.";
  }
  answer.textContent = message;
  answer.hidden = false;
});

function showAuthPanel(panel, portal = "") {
  document.body.classList.remove("home-view");
  document.body.classList.add("auth-view");
  byId("homeDashboard").hidden = true;
  byId("authPanel").hidden = false;
  byId("signinPanel").hidden = panel !== "signin";
  byId("signupPanel").hidden = panel !== "signup";
  state.expectedRole = panel === "signin"
    ? ({ Patient: "PATIENT", Doctor: "DOCTOR", Administrator: "ADMIN" }[portal] || "")
    : "";
  byId("adminSigninHint").hidden = portal !== "Administrator";
  if (panel === "signin") {
    byId("signinHeading").textContent = portal ? `${portal} sign in` : "Sign in";
    byId("signinIntro").textContent = portal
      ? `Sign in with your registered ${portal.toLowerCase()} account. Access is based on your verified role.`
      : "Use your registered email and password. Your account role determines your access.";
    byId("loginSubmit").textContent = portal ? `Continue to ${portal} portal` : "Sign in to your account";
  }
  window.scrollTo({ top: 0, behavior: "smooth" });
}

byId("homeSignup").addEventListener("click", () => showAuthPanel("signup"));
byId("homeOpRegistration").addEventListener("click", () => byId("opRegistrationSection").scrollIntoView({ behavior: "smooth" }));
byId("navSignup").addEventListener("click", () => showAuthPanel("signup"));
byId("homeSignin").addEventListener("click", () => showAuthPanel("signin"));
byId("navSignin").addEventListener("click", () => showAuthPanel("signin"));
document.querySelectorAll("[data-portal-login]").forEach((button) => {
  button.addEventListener("click", () => showAuthPanel("signin", button.dataset.portalLogin));
});
byId("navHome").addEventListener("click", () => {
  byId("authPanel").hidden = true;
  byId("workspace").hidden = true;
  byId("homeDashboard").hidden = false;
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
      setAdminView(target === "adminMetrics" ? "adminMetrics" : target);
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
  byId("patientDoctorConsent").required = show;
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
