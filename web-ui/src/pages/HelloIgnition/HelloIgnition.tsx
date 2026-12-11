import React, { useEffect, useState } from "react";
import {
  Button,
  DrawerTemplate,
  Drawer,
  // @ts-ignore
} from "@inductiveautomation/ignition-web-ui";
import { useGetInfoQuery } from "./HelloIgnition.service";
import "./_styles.scss";

type RegisterAlias = {
  name: string;
  project: string;
  readFn: string;
  writeFn?: string | null;
  dataType: string;
};

const HelloIgnitionPage = ({ removeMenuComponent, row }: any) => {
  const [open, setOpen] = useState(false);
  const [device, setDevice] = useState("MyDevice");
  const [aliases, setAliases] = useState<RegisterAlias[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  // @ts-ignore

  const load = async (name: string) => {
    setLoading(true);
    setError(null);
    try {
      const res = await fetch(
        `/data/web-ui-test/devices/${encodeURIComponent(name)}/aliases`,
        { headers: { Accept: "application/json" } }
      );
      if (!res.ok) throw new Error(`${res.status} ${res.statusText}`);
      setAliases(await res.json());
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
      setAliases([]);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (error) {
      console.error(error);
    }
  }, [error]);

  useEffect(() => {
    setOpen(true);
    load(device);
  }, []);

  const close = () => {
    setOpen(false);
    setTimeout(() => removeMenuComponent?.(), 300);
  };

  return (
    <>
      <Drawer anchor="right" id="storybook-drawer" open={open} onClose={close}>
        <DrawerTemplate
          id="storybook-drawer-template"
          onCancel={function noRefCheck() {}}
          onClose={function noRefCheck() {}}
          onComplete={function noRefCheck() {}}
          onPrevious={function noRefCheck() {}}
          onTabChange={function noRefCheck() {}}
          path={["Parent"]}
          selectedTab="one"
          tabs={[
            {
              label: "Item One",
              value: "one",
            },
            {
              label: "Item Two",
              value: "two",
            },
            {
              label: "Item Three",
              value: "three",
            },
          ]}
        >
          <div>
            {aliases.map((a) => (
              <tr key={a.name}>
                <td style={{ padding: 6 }}>{a.name}</td>
                <td style={{ padding: 6 }}>{a.project}</td>
                <td style={{ padding: 6 }}>
                  <code>{a.readFn}</code>
                </td>
                <td style={{ padding: 6 }}>
                  {a.writeFn ? <code>{a.writeFn}</code> : <em>read-only</em>}
                </td>
                <td style={{ padding: 6 }}>{a.dataType}</td>
              </tr>
            ))}
            {!loading && !error && aliases.length === 0 && (
              <tr>
                <td colSpan={5} style={{ padding: 6 }}>
                  <em>No aliases</em>
                </td>
              </tr>
            )}
          </div>
        </DrawerTemplate>
      </Drawer>
    </>
  );
};

export default HelloIgnitionPage;
