// SPDX-License-Identifier: GPL-3.0-or-later
using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Runtime.InteropServices;
using System.Security.Principal;
using System.Threading;
using System.Security.AccessControl;

internal static class CloseRunningApp
{
    private const string Launcher = "Goodtime-L.exe";
    private const string UpgradeEvent = @"Local\Goodtime-L.Upgrade.";

    private static int Main(string[] paths)
    {
        var targets = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach (string path in paths)
        {
            // An unset MSI directory expands to a relative path.
            if (Path.IsPathRooted(path) && Path.GetPathRoot(path).Length > 1 &&
                string.Equals(Path.GetFileName(path), Launcher, StringComparison.OrdinalIgnoreCase))
            {
                targets.Add(Path.GetFullPath(path));
            }
        }
        if (targets.Count == 0) return 0;

        using (var current = Process.GetCurrentProcess())
        using (var identity = WindowsIdentity.GetCurrent())
        {
            int session = current.SessionId;
            var running = new List<Process>();
            try
            {
                foreach (var process in Process.GetProcessesByName(Path.GetFileNameWithoutExtension(Launcher)))
                {
                    if (Matches(process, targets, identity.User, session))
                        running.Add(process);
                    else
                        process.Dispose();
                }
                if (running.Count == 0) return 0;

                bool acknowledged = false;
                foreach (var process in running)
                {
                    if (RequestUpgradeExit(process)) acknowledged = true;
                    else if (!process.HasExited) process.CloseMainWindow();
                }

                if (WaitForExit(running, acknowledged ? 15000 : 2500)) return 0;
                if (acknowledged) return 1; // Let a modern client finish flushing state.

                // Older versions have no upgrade event and may only hide their window.
                // Keep this fallback scoped to the matching launchers held above.
                foreach (var process in running)
                {
                    if (!process.HasExited) process.Kill();
                }
                return WaitForExit(running, 5000) ? 0 : 1;
            }
            catch (Win32Exception) { return 1; }
            catch (InvalidOperationException) { return WaitForExit(running, 3000) ? 0 : 1; }
            finally
            {
                foreach (var process in running) process.Dispose();
            }
        }
    }

    private static bool Matches(Process process, HashSet<string> targets, SecurityIdentifier user, int session)
    {
        try
        {
            return process.SessionId == session && targets.Contains(process.MainModule.FileName) &&
                IsOwnedBy(process, user);
        }
        catch (Win32Exception) { return false; }
        catch (InvalidOperationException) { return false; }
    }

    private static bool IsOwnedBy(Process process, SecurityIdentifier user)
    {
        IntPtr token;
        if (!OpenProcessToken(process.Handle, 0x0008, out token)) return false;
        try
        {
            using (var owner = new WindowsIdentity(token)) return user.Equals(owner.User);
        }
        finally { CloseHandle(token); }
    }

    private static bool RequestUpgradeExit(Process process)
    {
        try
        {
            using (var request = EventWaitHandle.OpenExisting(
                UpgradeEvent + process.Id.ToString(CultureInfo.InvariantCulture), EventWaitHandleRights.Modify))
                return request.Set();
        }
        catch (WaitHandleCannotBeOpenedException) { return false; }
    }

    private static bool WaitForExit(List<Process> running, int timeout)
    {
        var timer = Stopwatch.StartNew();
        foreach (var process in running)
        {
            if (!process.HasExited && !process.WaitForExit(Math.Max(0, timeout - (int)timer.ElapsedMilliseconds)))
                return false;
        }
        return true;
    }

    [DllImport("advapi32.dll", SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool OpenProcessToken(IntPtr process, uint access, out IntPtr token);

    [DllImport("kernel32.dll", SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool CloseHandle(IntPtr handle);
}
