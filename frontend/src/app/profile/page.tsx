import type { Metadata } from "next";
import { RequireAuth } from "@/components/auth";
import { ProfileView } from "@/features/auth/ProfileView";

export const metadata: Metadata = { title: "Profile" };

export default function ProfilePage() {
  return (
    <RequireAuth>
      <ProfileView />
    </RequireAuth>
  );
}
