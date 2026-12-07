// SPDX-License-Identifier: GPL-3.0-or-later
using System;
using System.ComponentModel;
using System.IO;
using System.Runtime.InteropServices;

namespace Goodtime.Installer
{
    public static class MsiLanguages
    {
        public static void ConfigurePackage(string package)
        {
            uint database;
            Check(MsiOpenDatabase(package, new IntPtr(1), out database), "Open MSI for upgrade and UI configuration");
            try
            {
                // MSI still removes its owned files and empty directories.
                Execute(database, "DELETE FROM `WixRemoveFolderEx`");
                // Keep old product removal inside the parent rollback transaction.
                int initialize = ReadSequence(database, "InstallInitialize");
                Execute(database, "UPDATE `InstallExecuteSequence` SET `Sequence`=" + (initialize + 1)
                    + " WHERE `Action`='RemoveExistingProducts'");
                EnableUpgradeElevation(database);
                Execute(database, "DELETE FROM `ControlEvent` WHERE `Dialog_`='BrowseDlg' AND `Control_`='NewFolder' AND `Event`='DirectoryListNew'");
                Execute(database, "UPDATE `Control` SET `Height`=15,`Control_Next`='GoodtimeDesktopShortcut' WHERE `Dialog_`='ExitDialog' AND `Control`='OptionalCheckBox'");
                Execute(database, "INSERT INTO `Control` (`Dialog_`,`Control`,`Type`,`X`,`Y`,`Width`,`Height`,`Attributes`,`Property`,`Text`,`Control_Next`) "
                    + "VALUES ('ExitDialog','GoodtimeDesktopShortcut','CheckBox',135,209,220,15,3,'GOODTIMEDESKTOPSHORTCUT','[GOODTIMEDESKTOPTEXT]','Finish')");
                Execute(database, "INSERT INTO `CheckBox` (`Property`,`Value`) VALUES ('GOODTIMEDESKTOPSHORTCUT','1')");
                Execute(database, "INSERT INTO `ControlCondition` (`Dialog_`,`Control_`,`Action`,`Condition`) "
                    + "VALUES ('ExitDialog','GoodtimeDesktopShortcut','Hide','Installed')");
                Check(MsiDatabaseCommit(database), "Save installer options");
            }
            finally { MsiCloseHandle(database); }
        }

        private static int ReadSequence(uint database, string action)
        {
            uint view;
            Check(MsiDatabaseOpenView(database, "SELECT `Sequence` FROM `InstallExecuteSequence` WHERE `Action`='" + action + "'", out view),
                "Find " + action);
            try
            {
                Check(MsiViewExecute(view, 0), "Read " + action);
                uint record;
                Check(MsiViewFetch(view, out record), "Read sequence number for " + action);
                try { return MsiRecordGetInteger(record, 1); }
                finally { MsiCloseHandle(record); }
            }
            finally { MsiCloseHandle(view); }
        }

        private static void EnableUpgradeElevation(uint database)
        {
            // Preserve per-user registration while allowing MSI to request elevation
            // when rollback must preserve security descriptors on a different volume.
            const uint wordCountProperty = 15;
            const int installerDoesNotRequireElevation = 8;
            uint summary;
            Check(MsiGetSummaryInformation(database, null, 1, out summary), "Open MSI summary");
            try
            {
                uint type, unusedBufferLength = 0;
                int wordCount;
                Check(MsiSummaryInfoGetProperty(summary, wordCountProperty, out type, out wordCount,
                    IntPtr.Zero, IntPtr.Zero, ref unusedBufferLength), "Read MSI package flags");
                Check(MsiSummaryInfoSetProperty(summary, wordCountProperty, type,
                    wordCount & ~installerDoesNotRequireElevation, IntPtr.Zero, null), "Allow MSI elevation");
                Check(MsiSummaryInfoPersist(summary), "Save MSI package flags");
            }
            finally { MsiCloseHandle(summary); }
        }

        private static void Execute(uint database, string sql)
        {
            uint view;
            Check(MsiDatabaseOpenView(database, sql, out view), "Open MSI installer options");
            try { Check(MsiViewExecute(view, 0), "Update MSI installer options"); }
            finally { MsiCloseHandle(view); }
        }

        public static void Embed(string package, string[] localizedPackages, int[] languageIds)
        {
            uint database;
            Check(MsiOpenDatabase(package, new IntPtr(1), out database), "Open base MSI");
            try
            {
                for (int i = 0; i < localizedPackages.Length; i++)
                {
                    string id = languageIds[i].ToString();
                    string transform = Path.Combine(Path.GetDirectoryName(package), id + ".mst");
                    Generate(database, localizedPackages[i], transform);
                    Store(database, id, transform);
                }

                uint summary;
                Check(MsiGetSummaryInformation(database, null, 1, out summary), "Open MSI summary");
                try
                {
                    string template = "x64;1033," + string.Join(",", languageIds);
                    Check(MsiSummaryInfoSetProperty(summary, 7, 30, 0, IntPtr.Zero, template), "Set package languages");
                    Check(MsiSummaryInfoPersist(summary), "Save package languages");
                }
                finally { MsiCloseHandle(summary); }
                Check(MsiDatabaseCommit(database), "Save MSI");
            }
            finally { MsiCloseHandle(database); }
        }

        private static void Generate(uint baseline, string localizedPath, string transform)
        {
            uint localized;
            Check(MsiOpenDatabase(localizedPath, IntPtr.Zero, out localized), "Open " + localizedPath);
            try
            {
                Check(MsiDatabaseGenerateTransform(localized, baseline, transform, 0, 0), "Generate " + transform);
                const int allowCodePageChange = 32;
                Check(MsiCreateTransformSummaryInfo(localized, baseline, transform, allowCodePageChange, 0),
                    "Set transform summary");
            }
            finally { MsiCloseHandle(localized); }
        }

        private static void Store(uint database, string id, string transform)
        {
            uint view;
            const string sql = "INSERT INTO `_Storages` (`Name`, `Data`) VALUES (?, ?)";
            Check(MsiDatabaseOpenView(database, sql, out view), "Open MSI streams");
            try
            {
                uint record = MsiCreateRecord(2);
                if (record == 0) throw new InvalidOperationException("Cannot create MSI stream record.");
                try
                {
                    Check(MsiRecordSetString(record, 1, id), "Set language " + id);
                    Check(MsiRecordSetStream(record, 2, transform), "Load language " + id);
                    Check(MsiViewExecute(view, record), "Embed language " + id);
                }
                finally { MsiCloseHandle(record); }
            }
            finally { MsiCloseHandle(view); }
        }

        private static void Check(uint result, string operation)
        {
            if (result != 0) throw new Win32Exception((int)result, operation + " failed (Windows Installer error " + result + ").");
        }

        [DllImport("msi.dll", CharSet = CharSet.Unicode)]
        private static extern uint MsiOpenDatabase(string path, IntPtr persistence, out uint database);
        [DllImport("msi.dll", CharSet = CharSet.Unicode)]
        private static extern uint MsiDatabaseGenerateTransform(uint database, uint reference, string path, int reserved1, int reserved2);
        [DllImport("msi.dll", CharSet = CharSet.Unicode)]
        private static extern uint MsiCreateTransformSummaryInfo(uint database, uint reference, string path, int errors, int validation);
        [DllImport("msi.dll", CharSet = CharSet.Unicode)]
        private static extern uint MsiDatabaseOpenView(uint database, string query, out uint view);
        [DllImport("msi.dll")]
        private static extern uint MsiViewFetch(uint view, out uint record);
        [DllImport("msi.dll")]
        private static extern int MsiRecordGetInteger(uint record, uint field);
        [DllImport("msi.dll")]
        private static extern uint MsiCreateRecord(uint fieldCount);
        [DllImport("msi.dll", CharSet = CharSet.Unicode)]
        private static extern uint MsiRecordSetString(uint record, uint field, string value);
        [DllImport("msi.dll", CharSet = CharSet.Unicode)]
        private static extern uint MsiRecordSetStream(uint record, uint field, string path);
        [DllImport("msi.dll")]
        private static extern uint MsiViewExecute(uint view, uint record);
        [DllImport("msi.dll", CharSet = CharSet.Unicode)]
        private static extern uint MsiGetSummaryInformation(uint database, string path, uint updateCount, out uint summary);
        [DllImport("msi.dll", CharSet = CharSet.Unicode)]
        private static extern uint MsiSummaryInfoGetProperty(uint summary, uint property, out uint type, out int integer,
            IntPtr time, IntPtr value, ref uint valueLength);
        [DllImport("msi.dll", CharSet = CharSet.Unicode)]
        private static extern uint MsiSummaryInfoSetProperty(uint summary, uint property, uint type, int integer, IntPtr time, string value);
        [DllImport("msi.dll")]
        private static extern uint MsiSummaryInfoPersist(uint summary);
        [DllImport("msi.dll")]
        private static extern uint MsiDatabaseCommit(uint database);
        [DllImport("msi.dll")]
        private static extern uint MsiCloseHandle(uint handle);
    }
}
