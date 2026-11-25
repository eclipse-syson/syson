package P {
    attribute rightOperand = f(7) + 2147483648;
    attribute leftOperand = 2147483648 + f(7);
    attribute argument = f(2147483648, 7);
    attribute afterFailure = 7;
}
