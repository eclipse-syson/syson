state def S {
    attribute count;
    state A;
    if false do assign count := 1 then B;
    if true then B;
    then C;
    state B;
    state C;
}
