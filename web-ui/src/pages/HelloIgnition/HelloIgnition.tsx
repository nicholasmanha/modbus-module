import React, { useEffect, useRef, useState } from "react";
import {
  Button,
  DrawerTemplate,
  Drawer,
  TextInput,
  // @ts-ignore
} from "@inductiveautomation/ignition-web-ui";
import "./_styles.scss";

// Shape the server stores and returns
type RegisterAlias = {
  name: string;
  unitId: number | null;
  functionCode: string;
  address: number;
  count: number;
  project: string;
  readFn: string;
  writeFn?: string | null;
  dataType: string;
};

type FieldKey = keyof RegisterAlias;

// While editing, every field is a string. rowId is only used by React.
type Row = { rowId: number } & Record<FieldKey, string>;

// minWidth keeps each column from collapsing to its header's width
const FIELDS: {
  key: FieldKey;
  label: string;
  numeric?: boolean;
  minWidth: number;
}[] = [
  { key: "name", label: "Name", minWidth: 180 },
  { key: "unitId", label: "Unit ID", numeric: true, minWidth: 90 },
  { key: "functionCode", label: "Function code", minWidth: 110 },
  { key: "address", label: "Address", numeric: true, minWidth: 100 },
  { key: "count", label: "# Registers", numeric: true, minWidth: 100 },
  { key: "project", label: "Project", minWidth: 160 },
  { key: "readFn", label: "Read function", minWidth: 200 },
  { key: "writeFn", label: "Write function", minWidth: 200 },
  { key: "dataType", label: "Data type", minWidth: 120 },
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

const HelloIgnitionPage = ({ deviceConfig, removeMenuComponent }: any) => {
  const device: string | undefined = deviceConfig?.name;
  const [open, setOpen] = useState(false);
  const [rows, setRows] = useState<Row[]>([]);
  const [loading, setLoading] = useState(true);
  const [loaded, setLoaded] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const nextId = useRef(0);

  // server alias -> editable row (everything becomes a string)
  const toRow = (alias: Partial<RegisterAlias>): Row => ({
    rowId: nextId.current++,
    name: alias.name ?? "",
    unitId: alias.unitId == null ? "" : String(alias.unitId),
    functionCode: alias.functionCode ?? "HR",
    address: alias.address == null ? "" : String(alias.address),
    count: alias.count == null ? "1" : String(alias.count),
    project: alias.project ?? "",
    readFn: alias.readFn ?? "",
    writeFn: alias.writeFn ?? "",
    dataType: alias.dataType ?? "",
  });

  // editable row -> server alias; throws a readable error on bad numbers
  const toAlias = (r: Row, index: number): RegisterAlias => {
    const where = `Row ${index + 1}${r.name ? ` (${r.name})` : ""}`;
    const int = (value: string, label: string) => {
      const n = Number(value);
      if (value.trim() === "" || !Number.isInteger(n))
        throw new Error(`${where}: ${label} must be a whole number`);
      return n;
    };
    return {
      name: r.name.trim(),
      unitId: r.unitId.trim() === "" ? null : int(r.unitId, "Unit ID"),
      functionCode: r.functionCode.trim().toUpperCase(),
      address: int(r.address, "Address"),
      count: int(r.count, "# Registers"),
      project: r.project.trim(),
      readFn: r.readFn.trim(),
      writeFn: r.writeFn.trim() ? r.writeFn.trim() : null,
      dataType: r.dataType.trim(),
    };
  };

  const load = async () => {
    if (!device) {
      setError("No device was passed to this drawer.");
      setLoading(false);
      return;
    }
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
    if (!device) {
      setError("No device was passed to this drawer.");
      return;
    }
    setSaving(true);
    setError(null);
    try {
      const body: RegisterAlias[] = rows.map(toAlias); // may throw on bad numbers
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

  const update = (rowId: number, key: FieldKey, value: string) =>
    setRows((current) =>
      current.map((r) => (r.rowId === rowId ? { ...r, [key]: value } : r))
    );

  const addRow = () => setRows((current) => [...current, toRow({})]);

  const removeRow = (rowId: number) =>
    setRows((current) => current.filter((r) => r.rowId !== rowId));

  useEffect(() => {
    setOpen(true);
  }, []);

  useEffect(() => {
    load();
  }, [device]);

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
        path={["Devices", device ?? "(unknown)"]}
        selectedTab="aliases"
        tabs={[{ label: "Aliases", value: "aliases" }]}
      >
        <div className="alias-drawer-content">
          {error && <div role="alert">{error}</div>}
          {loading && <em>Loading...</em>}

          <div className="alias-table-wrap">
            <table className="alias-table">
              <thead>
                <tr>
                  {FIELDS.map((f) => (
                    <th
                      key={f.key}
                      style={{
                        padding: 6,
                        minWidth: f.minWidth,
                        textAlign: "left",
                      }}
                    >
                      {f.label}
                    </th>
                  ))}
                  <th />
                </tr>
              </thead>
              <tbody>
                {rows.map((r) => (
                  <tr key={r.rowId}>
                    {FIELDS.map((f) => (
                      <td
                        key={f.key}
                        style={{ padding: 6, minWidth: f.minWidth }}
                      >
                        <TextInput
                          id={`alias-${r.rowId}-${f.key}`}
                          value={r[f.key] ?? ""}
                          onChange={(e: any) =>
                            update(
                              r.rowId,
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
                      <Button onClick={() => removeRow(r.rowId)}>Remove</Button>
                    </td>
                  </tr>
                ))}
                {!loading && loaded && rows.length === 0 && (
                  <tr>
                    <td colSpan={FIELDS.length + 1} style={{ padding: 6 }}>
                      <em>No aliases</em>
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>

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
