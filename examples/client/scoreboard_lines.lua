-- Load on a server with a sidebar. The first row gets a prefix and
-- "Coins" becomes "Balance". Unload the script to restore the original text.
registerScoreboardLine(function(line)
    local text = line.text:gsub("Coins", "Balance")
    if line.index == 1 then return "> " .. text end
    return text
end)
