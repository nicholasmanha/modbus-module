import React from "react";
import { Provider } from "react-redux";
import store from "../../store";
import HelloIgnition from "../HelloIgnition";

const RootPage = (props: any) => {
  return (
    <Provider store={store}>
      <HelloIgnition {...props} />
    </Provider>
  );
};

export default RootPage;
