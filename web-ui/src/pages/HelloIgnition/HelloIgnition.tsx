import React, { useEffect, useState } from "react";
import {
  Button,
  DrawerTemplate,
  Drawer,
  // @ts-ignore
} from "@inductiveautomation/ignition-web-ui";
import { useGetInfoQuery } from "./HelloIgnition.service";
import "./_styles.scss";

const HelloIgnitionPage = ({ removeMenuComponent, row }: any) => {
  const [open, setOpen] = useState(false);
  // @ts-ignore

  const { data, isLoading, error } = useGetInfoQuery("info", {
    selectFromResult: ({ data, isLoading, error }) => ({
      data,
      isLoading,
      error,
    }),
  });

  useEffect(() => {
    if (error) {
      console.error(error);
    }
  }, [error]);

  useEffect(() => {
    setOpen(true);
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
          <div
            style={{
              background: "#F2E9F5",
              border: "2px dashed #7E29A3",
              height: "1000px",
            }}
          >
            <span>Parent Content: one</span>
          </div>
        </DrawerTemplate>
      </Drawer>
    </>
  );
};

export default HelloIgnitionPage;
