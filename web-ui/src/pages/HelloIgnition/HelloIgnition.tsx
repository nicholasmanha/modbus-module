import React, { useEffect, useRef, useState } from "react";
import {
  Button,
  DrawerTemplate,
  Drawer,
  TextInput,
  // @ts-ignore
} from "@inductiveautomation/ignition-web-ui";
import "./_styles.scss";

type RegisterAlias = {
  name: string;
  project: string;
  readFn: string;
  writeFn?: string | null;
  dataType: string;
};

// rowId is only used by React; it is stripped before saving
type Row = RegisterAlias & { rowId: number };

const FIELDS: { key: keyof RegisterAlias; label: string }[] = [
  { key: "name", label: "Name" },
  { key: "project", label: "Project" },
  { key: "readFn", label: "Read function" },
  { key: "writeFn", label: "Write function" },
  { key: "dataType", label: "Data type" },
];

const aliasUrl = (device: string) =>
  `/data/web-ui-test/devices/${encodeURIComponent(device)}/aliases`;

const getCsrfToken = async (): Promise<string> => {
  const res = await fetch("/data/app/session", {
    headers: { Accept: "application/json" },
  });
  if (!res.ok) throw new Error(`Session: ${res.status} ${res.statusText}`);
  const { csrfToken } = await res.json();
  if (!csrfToken)
    throw new Error("No CSRF token in session. Are you logged in?");
  return csrfToken;
};

const HelloIgnitionPage = ({ removeMenuComponent, row }: any) => {
  console.log("row:", row);
  const device: string = row?.name ?? "test";
  const [open, setOpen] = useState(false);
  const [rows, setRows] = useState<Row[]>([]);
  const [loading, setLoading] = useState(true);
  const [loaded, setLoaded] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const nextId = useRef(0);

  const toRow = (alias: RegisterAlias): Row => ({
    ...alias,
    rowId: nextId.current++,
  });

  const load = async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await fetch(aliasUrl(device), {
        headers: { Accept: "application/json" },
      });
      if (!res.ok) throw new Error(`${res.status} ${res.statusText}`);
      const data: RegisterAlias[] = await res.json();
      setRows(data.map(toRow));
      setLoaded(true);
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setLoading(false);
    }
  };

  const save = async () => {
    setSaving(true);
    setError(null);
    try {
      const body: RegisterAlias[] = rows.map(({ rowId, ...alias }) => ({
        ...alias,
        writeFn: alias.writeFn?.trim() ? alias.writeFn : null,
      }));
      const csrfToken = await getCsrfToken();
      const res = await fetch(aliasUrl(device), {
        method: "PUT",
        headers: {
          "Content-Type": "application/json",
          Accept: "application/json",
          "X-CSRF-Token": csrfToken,
        },
        body: JSON.stringify(body),
      });
      if (!res.ok) throw new Error(`${res.status} ${res.statusText}`);
      const result = await res.json();
      if (!result.success) throw new Error(result.message ?? "Save failed");
      await load(); // show what the server actually stored
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setSaving(false);
    }
  };

  const update = (rowId: number, key: keyof RegisterAlias, value: string) =>
    setRows((current) =>
      current.map((r) => (r.rowId === rowId ? { ...r, [key]: value } : r))
    );

  const addRow = () =>
    setRows((current) => [
      ...current,
      toRow({ name: "", project: "", readFn: "", writeFn: "", dataType: "" }),
    ]);

  const removeRow = (rowId: number) =>
    setRows((current) => current.filter((r) => r.rowId !== rowId));

  useEffect(() => {
    setOpen(true);
    load();
  }, []);

  const close = () => {
    setOpen(false);
    setTimeout(() => removeMenuComponent?.(), 300);
  };

  return (
    <Drawer anchor="right" id="alias-drawer" open={open} onClose={close}>
      <DrawerTemplate
        id="alias-drawer-template"
        onCancel={close}
        onClose={close}
        onComplete={save}
        onPrevious={function noRefCheck() {}}
        onTabChange={function noRefCheck() {}}
        path={["Devices", device]}
        selectedTab="aliases"
        tabs={[{ label: "Aliases", value: "aliases" }]}
      >
        <div>
          {error && <div role="alert">{error}</div>}
          {loading && <em>Loading...</em>}

          <table>
            <thead>
              <tr>
                {FIELDS.map((f) => (
                  <th key={f.key} style={{ padding: 6 }}>
                    {f.label}
                  </th>
                ))}
                <th />
              </tr>
            </thead>
            <tbody>
              {rows.map((row) => (
                <tr key={row.rowId}>
                  {FIELDS.map((f) => (
                    <td key={f.key} style={{ padding: 6 }}>
                      <TextInput
                        id={`alias-${row.rowId}-${f.key}`}
                        value={row[f.key] ?? ""}
                        onChange={(e: any) =>
                          update(
                            row.rowId,
                            f.key,
                            e?.target ? e.target.value : e
                          )
                        }
                        onAdornmentClick={() => {}}
                        onBlur={() => {}}
                        onFocus={() => {}}
                        onKeyDown={() => {}}
                        onKeyUp={() => {}}
                      />
                    </td>
                  ))}
                  <td>
                    <Button onClick={() => removeRow(row.rowId)}>Remove</Button>
                  </td>
                </tr>
              ))}
              {!loading && loaded && rows.length === 0 && (
                <tr>
                  <td colSpan={6} style={{ padding: 6 }}>
                    <em>No aliases</em>
                  </td>
                </tr>
              )}
            </tbody>
          </table>

          <Button onClick={addRow} disabled={!loaded || saving}>
            Add alias
          </Button>
          <Button onClick={save} disabled={!loaded || saving}>
            {saving ? "Saving..." : "Save"}
          </Button>
        </div>
      </DrawerTemplate>
    </Drawer>
  );
};

export default HelloIgnitionPage;
