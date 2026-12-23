"use client";
import { signOut } from "../lib/sign-out";
import { Button } from "./button";

export const SignOutButton = () => <Button tone="secondary" onClick={() => void signOut()}>Sign out</Button>;
