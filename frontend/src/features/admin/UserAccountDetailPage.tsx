import { useCallback, useEffect, useState } from "react";
import { Link as RouterLink, useNavigate, useParams } from "react-router-dom";
import {
  Alert,
  Box,
  Breadcrumbs,
  Button,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  FormControl,
  Grid2,
  InputLabel,
  Link,
  MenuItem,
  Paper,
  Select,
  Stack,
  Typography,
} from "@mui/material";
import {
  deleteUnverifiedUser,
  disableAdminUser,
  enableAdminUser,
  getAdminUser,
  listAdminUsers,
  listDepartments,
  resendUserVerification,
  updateAdminUser,
  type AdminUserDetail,
  type AdminUserItem,
  type ReferenceItem,
} from "../../api/adminApi";
import { ReferenceOption } from "../../components/ReferenceOption";
import { extractErrorCode, extractErrorMessage } from "../../api/client";
import type { UserRole } from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { ConfirmDialog } from "../../components/ConfirmDialog";
import { StatusChip } from "../../components/StatusChip";
import { ResetTwoFactorDialog } from "./ResetTwoFactorDialog";
import { SetPasswordDialog } from "./SetPasswordDialog";

const ASSIGNABLE_ROLES: { value: UserRole; label: string }[] = [
  { value: "PENDING", label: "Pending" },
  { value: "RECRUIT", label: "Recruit" },
  { value: "MANAGER", label: "Manager" },
  { value: "ADMIN", label: "Admin" },
];

const POLICY_LABEL = {
  NOT_AVAILABLE: "Not available",
  OPTIONAL: "Optional",
  MANDATORY: "Mandatory",
} as const;

function formatDateTime(value: string | null | undefined): string {
  return value ? new Date(value).toLocaleString() : "—";
}

function Fact({
  label,
  children,
}: {
  label: string;
  children: React.ReactNode;
}) {
  return (
    <Grid2 size={{ xs: 12, sm: 6, md: 4 }}>
      <Stack spacing={0.5}>
        <Typography variant="caption" color="text.secondary">
          {label}
        </Typography>
        <Box sx={{ typography: "body2", fontWeight: 500 }}>{children}</Box>
      </Stack>
    </Grid2>
  );
}

async function loadActiveManagers(
  departmentId: string,
): Promise<AdminUserItem[]> {
  const collected: AdminUserItem[] = [];
  let page = 0;
  let last = false;
  while (!last) {
    const res = await listAdminUsers({
      role: ["MANAGER"],
      status: ["ACTIVE"],
      department_id: departmentId,
      page,
      size: 100,
    });
    collected.push(...res.content);
    last = res.last;
    page += 1;
  }
  return collected;
}

/** `/admin/users/:id` (US-65): every per-user Admin action lives here. */
export function UserAccountDetailPage() {
  const { id = "" } = useParams();
  const navigate = useNavigate();
  const { user: currentUser } = useAuth();
  const [detail, setDetail] = useState<AdminUserDetail | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [notice, setNotice] = useState<{
    severity: "success" | "error";
    message: string;
  } | null>(null);
  const [departments, setDepartments] = useState<ReferenceItem[]>([]);
  const [managers, setManagers] = useState<AdminUserItem[]>([]);

  const [role, setRole] = useState<UserRole>("PENDING");
  const [departmentId, setDepartmentId] = useState("");
  const [managerId, setManagerId] = useState("");
  const [saveError, setSaveError] = useState<string | null>(null);
  const [conflict, setConflict] = useState(false);
  const [saving, setSaving] = useState(false);

  const [disableOpen, setDisableOpen] = useState(false);
  const [replacementId, setReplacementId] = useState("");
  const [disableError, setDisableError] = useState<string | null>(null);
  const [disabling, setDisabling] = useState(false);
  const [deleteOpen, setDeleteOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [resetTarget, setResetTarget] = useState<{
    id: string;
    name: string;
  } | null>(null);
  const [passwordTarget, setPasswordTarget] = useState<{
    id: string;
    name: string;
  } | null>(null);

  const reload = useCallback(async () => {
    try {
      const next = await getAdminUser(id);
      setDetail(next);
      setRole(next.user.role);
      setDepartmentId(next.user.departmentId ?? "");
      setManagerId(next.user.managerId ?? "");
      setConflict(false);
      setSaveError(null);
      setLoadError(null);
    } catch (err) {
      setLoadError(extractErrorMessage(err, "Failed to load this user."));
    }
  }, [id]);

  useEffect(() => {
    void reload();
    listDepartments(true)
      .then(setDepartments)
      .catch(() => setDepartments([]));
  }, [reload]);

  useEffect(() => {
    if (!departmentId) {
      setManagers([]);
      return;
    }
    let cancelled = false;
    loadActiveManagers(departmentId)
      .then((list) => !cancelled && setManagers(list))
      .catch(() => !cancelled && setManagers([]));
    return () => {
      cancelled = true;
    };
  }, [departmentId]);

  if (loadError && !detail) {
    return (
      <Stack spacing={2}>
        <Alert severity="error">{loadError}</Alert>
        <Box>
          <Button component={RouterLink} to="/admin/users">
            Back to Manage Users
          </Button>
        </Box>
      </Stack>
    );
  }
  if (!detail) {
    return (
      <Box sx={{ display: "flex", justifyContent: "center", py: 6 }}>
        <CircularProgress aria-label="Loading user" />
      </Box>
    );
  }

  const u = detail.user;
  const unverified = u.role === "EMAIL_VERIFICATION";
  const isSelf = u.id === currentUser?.id;
  const eligibleManagers = managers.filter(
    (m) => m.departmentId === departmentId && m.id !== u.id,
  );
  const replacements = managers.filter(
    (m) => m.departmentId === u.departmentId && m.id !== u.id,
  );
  const needsHandover = u.role === "MANAGER" && u.activeReportCount > 0;

  const save = async () => {
    if ((role === "RECRUIT" || role === "MANAGER") && !departmentId) {
      setSaveError(
        "A department is required for Recruit and Manager accounts.",
      );
      return;
    }
    setSaving(true);
    setSaveError(null);
    setConflict(false);
    try {
      await updateAdminUser(u.id, {
        role,
        departmentId: departmentId || null,
        managerId: role === "RECRUIT" && managerId ? managerId : null,
        version: u.version,
      });
      setNotice({ severity: "success", message: "Changes saved." });
      await reload();
    } catch (err) {
      setConflict(extractErrorCode(err) === "OPTIMISTIC_LOCK_CONFLICT");
      setSaveError(extractErrorMessage(err, "Failed to update user."));
    } finally {
      setSaving(false);
    }
  };

  const confirmDisable = async () => {
    if (needsHandover && !replacementId) {
      setDisableError(
        "Please select a replacement manager from the same department.",
      );
      return;
    }
    setDisabling(true);
    setDisableError(null);
    try {
      await disableAdminUser(u.id, {
        version: u.version,
        replacementManagerId: replacementId || null,
      });
      setDisableOpen(false);
      setNotice({
        severity: "success",
        message: `${u.name} has been disabled and signed out everywhere.`,
      });
      await reload();
    } catch (err) {
      setDisableError(extractErrorMessage(err, "Failed to disable user."));
    } finally {
      setDisabling(false);
    }
  };

  const run = async (
    action: () => Promise<void>,
    success: string,
    failure: string,
  ) => {
    setBusy(true);
    setNotice(null);
    try {
      await action();
      setNotice({ severity: "success", message: success });
      await reload();
    } catch (err) {
      setNotice({
        severity: "error",
        message: extractErrorMessage(err, failure),
      });
    } finally {
      setBusy(false);
    }
  };

  const confirmDelete = async () => {
    setBusy(true);
    try {
      await deleteUnverifiedUser(u.id);
      navigate("/admin/users", { replace: true });
    } catch (err) {
      setDeleteOpen(false);
      setNotice({
        severity: "error",
        message: extractErrorMessage(err, "Failed to delete this account."),
      });
    } finally {
      setBusy(false);
    }
  };

  return (
    <Stack spacing={2.5} sx={{ maxWidth: 960 }}>
      <Breadcrumbs>
        <Link component={RouterLink} to="/admin/users" underline="hover">
          Manage Users
        </Link>
        <Typography color="text.primary">{u.name}</Typography>
      </Breadcrumbs>
      <Box>
        <Typography variant="h4">{u.name}</Typography>
        <Typography variant="body2" color="text.secondary">
          {u.email}
        </Typography>
      </Box>

      {notice && (
        <Alert severity={notice.severity} onClose={() => setNotice(null)}>
          {notice.message}
        </Alert>
      )}

      <Paper sx={{ p: 3 }}>
        <Stack spacing={2}>
          <Typography variant="h6">Account</Typography>
          <Grid2 container spacing={2}>
            <Fact label="Role">
              <StatusChip code={u.role} />
            </Fact>
            <Fact label="Status">
              <StatusChip code={u.accountStatus} />
            </Fact>
            <Fact label="Start date">{u.startDate ?? "—"}</Fact>
            <Fact label="Signed up">{formatDateTime(u.createdAt)}</Fact>
            <Fact label="Last sign-in">
              {formatDateTime(detail.lastLoginAt)}
            </Fact>
            <Fact label="Email verified">
              {unverified ? "Not yet" : formatDateTime(detail.emailVerifiedAt)}
            </Fact>
          </Grid2>
        </Stack>
      </Paper>

      {unverified ? (
        <Paper sx={{ p: 3 }}>
          <Stack spacing={2}>
            <Typography variant="h6">Email verification</Typography>
            <Alert severity="warning">
              This account hasn't verified its email address, so no role can be
              assigned. It will be deleted automatically after{" "}
              {formatDateTime(u.verificationExpiresAt)} unless verified.
            </Alert>
            <Typography variant="body2" color="text.secondary">
              Verification emails sent today:{" "}
              {detail.verificationLinksSentToday ?? 0} of 5.
            </Typography>
            <Stack direction="row" spacing={1}>
              <Button
                variant="outlined"
                disabled={busy}
                onClick={() =>
                  void run(
                    () => resendUserVerification(u.id),
                    `A new verification link was sent to ${u.email}.`,
                    "Failed to send the verification email.",
                  )
                }
              >
                Resend verification link
              </Button>
              <Button
                variant="outlined"
                color="error"
                disabled={busy}
                onClick={() => setDeleteOpen(true)}
              >
                Delete account
              </Button>
            </Stack>
          </Stack>
        </Paper>
      ) : (
        <>
          <Paper sx={{ p: 3 }}>
            <Stack spacing={2} sx={{ maxWidth: 480 }}>
              <Typography variant="h6">Role &amp; assignment</Typography>
              {saveError && (
                <Alert
                  severity={conflict ? "warning" : "error"}
                  action={
                    conflict ? (
                      <Button
                        color="inherit"
                        size="small"
                        onClick={() => void reload()}
                      >
                        Reload Latest
                      </Button>
                    ) : undefined
                  }
                >
                  {saveError}
                </Alert>
              )}
              <FormControl fullWidth size="small">
                <InputLabel id="detail-role-label">Role</InputLabel>
                <Select
                  labelId="detail-role-label"
                  label="Role"
                  value={role}
                  onChange={(e) => {
                    const next = e.target.value as UserRole;
                    setRole(next);
                    if (next !== "RECRUIT") setManagerId("");
                  }}
                >
                  {ASSIGNABLE_ROLES.map((opt) => (
                    <MenuItem key={opt.value} value={opt.value}>
                      {opt.label}
                    </MenuItem>
                  ))}
                </Select>
              </FormControl>
              <FormControl fullWidth size="small">
                <InputLabel id="detail-dept-label">Department</InputLabel>
                <Select
                  labelId="detail-dept-label"
                  label="Department"
                  value={departmentId}
                  onChange={(e) => {
                    setDepartmentId(e.target.value);
                    setManagerId("");
                  }}
                >
                  <MenuItem value="">None</MenuItem>
                  {departments
                    // Inactive departments can't be newly assigned; a user already in one keeps it.
                    .filter(
                      (d) =>
                        d.active !== false ||
                        d.id === detail?.user.departmentId,
                    )
                    .map((d) => (
                      <MenuItem key={d.id} value={d.id}>
                        <ReferenceOption name={d.name} active={d.active} />
                      </MenuItem>
                    ))}
                </Select>
              </FormControl>
              {role === "RECRUIT" && (
                <FormControl fullWidth size="small">
                  <InputLabel id="detail-mgr-label">Manager</InputLabel>
                  <Select
                    labelId="detail-mgr-label"
                    label="Manager"
                    value={
                      eligibleManagers.some((m) => m.id === managerId)
                        ? managerId
                        : ""
                    }
                    onChange={(e) => setManagerId(e.target.value)}
                  >
                    <MenuItem value="">Auto-assign (least reports)</MenuItem>
                    {eligibleManagers.map((m) => (
                      <MenuItem key={m.id} value={m.id}>
                        {m.name} ({m.activeReportCount} reports)
                      </MenuItem>
                    ))}
                  </Select>
                </FormControl>
              )}
              <Box>
                <Button
                  variant="contained"
                  onClick={() => void save()}
                  disabled={saving}
                >
                  {saving ? "Saving..." : "Save"}
                </Button>
              </Box>
            </Stack>
          </Paper>

          <Paper sx={{ p: 3 }}>
            <Stack spacing={2}>
              <Typography variant="h6">Security</Typography>
              <Grid2 container spacing={2}>
                <Fact label="Two-factor">
                  {detail.twoFactor.enrolled ? "Enrolled" : "Not enrolled"}
                </Fact>
                <Fact label="Two-factor policy for role">
                  {POLICY_LABEL[detail.twoFactor.policy]}
                </Fact>
                <Fact label="Recovery codes left">
                  {detail.twoFactor.enrolled
                    ? detail.twoFactor.recoveryCodesRemaining
                    : "—"}
                </Fact>
                <Fact label="Password changed">
                  {formatDateTime(detail.passwordChangedAt)}
                </Fact>
                <Fact label="Temporary password">
                  {detail.temporaryPasswordPending
                    ? `Must change at sign-in · expires ${formatDateTime(detail.temporaryPasswordExpiresAt)}`
                    : "None"}
                </Fact>
                <Fact label="Last sign-out everywhere">
                  {formatDateTime(detail.lastSessionRevocationAt)}
                </Fact>
              </Grid2>
              {isSelf ? (
                <Typography variant="body2" color="text.secondary">
                  Use your Account page to change your own password or
                  two-factor settings.
                </Typography>
              ) : (
                <Stack direction="row" spacing={1}>
                  <Button
                    variant="outlined"
                    onClick={() =>
                      setPasswordTarget({ id: u.id, name: u.name })
                    }
                  >
                    Set password
                  </Button>
                  {detail.twoFactor.enrolled && (
                    <Button
                      variant="outlined"
                      color="warning"
                      onClick={() => setResetTarget({ id: u.id, name: u.name })}
                    >
                      Reset two-factor
                    </Button>
                  )}
                </Stack>
              )}
            </Stack>
          </Paper>
        </>
      )}

      {!unverified && (
        <Paper sx={{ p: 3 }}>
          <Stack spacing={1.5}>
            <Typography variant="h6">
              {u.accountStatus === "ACTIVE"
                ? "Disable account"
                : "Re-enable account"}
            </Typography>
            <Typography variant="body2" color="text.secondary">
              {u.accountStatus === "ACTIVE"
                ? "Disabling immediately signs this user out everywhere and prevents sign-in."
                : "Re-enabling lets this user sign in again."}
            </Typography>
            <Box>
              {u.accountStatus === "ACTIVE" ? (
                <Button
                  variant="outlined"
                  color="error"
                  onClick={() => {
                    setReplacementId("");
                    setDisableError(null);
                    setDisableOpen(true);
                  }}
                >
                  Disable
                </Button>
              ) : (
                <Button
                  variant="outlined"
                  color="success"
                  disabled={busy}
                  onClick={() =>
                    void run(
                      () =>
                        enableAdminUser(u.id, { version: u.version }).then(
                          () => undefined,
                        ),
                      `${u.name} has been re-enabled.`,
                      "Failed to enable user.",
                    )
                  }
                >
                  Re-enable
                </Button>
              )}
            </Box>
          </Stack>
        </Paper>
      )}

      <Dialog
        open={disableOpen}
        onClose={() => setDisableOpen(false)}
        maxWidth="xs"
        fullWidth
      >
        <DialogTitle>Disable Account — {u.name}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            {disableError && <Alert severity="error">{disableError}</Alert>}
            <Typography variant="body2" color="text.secondary">
              Disabling this account immediately revokes all active sessions and
              prevents sign-in.
            </Typography>
            {needsHandover && (
              <>
                <Alert severity="warning">
                  This manager currently has{" "}
                  <strong>{u.activeReportCount}</strong> active recruit(s).
                  Select a same-department replacement manager for atomic
                  handover of active recruits and open diary entries.
                </Alert>
                <FormControl fullWidth size="small">
                  <InputLabel id="replacement-mgr-label">
                    Replacement Manager
                  </InputLabel>
                  <Select
                    labelId="replacement-mgr-label"
                    label="Replacement Manager"
                    value={replacementId}
                    onChange={(e) => setReplacementId(e.target.value)}
                  >
                    {replacements.map((m) => (
                      <MenuItem key={m.id} value={m.id}>
                        {m.name} ({m.activeReportCount} reports)
                      </MenuItem>
                    ))}
                  </Select>
                </FormControl>
              </>
            )}
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setDisableOpen(false)} disabled={disabling}>
            Cancel
          </Button>
          <Button
            variant="contained"
            color="error"
            onClick={() => void confirmDisable()}
            disabled={disabling}
          >
            {disabling ? "Disabling..." : "Confirm Disable"}
          </Button>
        </DialogActions>
      </Dialog>

      <ConfirmDialog
        open={deleteOpen}
        title="Delete this account?"
        message={`${u.email} will be permanently deleted. They can sign up again later.`}
        confirmLabel="Delete"
        confirmColor="error"
        isSubmitting={busy}
        onCancel={() => setDeleteOpen(false)}
        onConfirm={() => void confirmDelete()}
      />
      <ResetTwoFactorDialog
        target={resetTarget}
        onClose={() => setResetTarget(null)}
        onDone={(name) => {
          setResetTarget(null);
          setNotice({
            severity: "success",
            message: `Two-factor authentication was reset for ${name}. They have been signed out everywhere.`,
          });
          void reload();
        }}
      />
      <SetPasswordDialog
        target={passwordTarget}
        onClose={() => setPasswordTarget(null)}
        onDone={(name) => {
          setPasswordTarget(null);
          setNotice({
            severity: "success",
            message: `Temporary password set for ${name}. They have been signed out and must change it at their next sign-in.`,
          });
          void reload();
        }}
      />
    </Stack>
  );
}
