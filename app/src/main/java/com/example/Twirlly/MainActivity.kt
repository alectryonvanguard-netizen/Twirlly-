        0 -> FeedScreen(vm, { tab = 4 }, openUser, overlay != null)
                1 -> DiscoverScreen(vm, onUser = { overlay = Overlay.User(it) }) { ids: List<Long>, start: Int -> overlay = Overlay.Viewer(ids, start) }
                2 -> Unit
                3 -> InboxScreen(vm) { ids: List<Long>, start: Int -> overlay = Overlay.Viewer(ids, start) }
                else -> ProfileScreen(
                    vm,
                    onSettings = { gate { overlay = Overlay.SettingsPage } },
                    onEdit = { gate { overlay = Overlay.EditPage } },
                    onOpen = { ids: List<Long>, start: Int -> overlay = Overlay.Viewer(ids, start) },
                    onLive = { gate { overlay = Overlay.Live(false) } },
                    onDraft = { json -> gate { overlay = Overlay.Editor(emptyList(), json) } }
                )