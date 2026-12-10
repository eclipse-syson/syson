package P1 {
  state state1 {// single line note
    entry; then state2;

    state b;
      if  c == false then state3;

    state state3 {
      do action references action1;
    }

    transition first state3 if  d == true do action references e then f;
  }
}
